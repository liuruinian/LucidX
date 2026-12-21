package com.lucidx.system.app;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.io.RowError;
import com.lucidx.common.io.SheetFormat;
import com.lucidx.common.io.SheetLimits;
import com.lucidx.common.io.TabularData;
import com.lucidx.system.app.service.AssetExchangeService;
import com.lucidx.system.app.service.AssetImportRejected;
import com.lucidx.system.app.service.PermissionQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

@TestPropertySource(properties = "lucidx.business.asset.enabled=true")
class AssetExchangeIntegrationTest extends AbstractPersistenceIntegrationTest {
    private static final String HEADER = "code,name,quantity,enabled";

    private static final String EMAIL = HEADER + ",email\n";

    private final PermissionQueryService permissions;

    private final AssetExchangeService exchange;

    @Autowired
    AssetExchangeIntegrationTest(PermissionQueryService permissions, AssetExchangeService exchange) {
        this.permissions = permissions;
        this.exchange = exchange;
    }

    @Test
    void reportsEveryBadRowWithoutLeakingValuesOrWritingTheValidPrefix() throws Exception {
        withActor(actor -> {
            var error = reject(EMAIL + """
                A,设备,1,true,alex@example.org
                B,设备,x,true,b@example.org
                C,设备,1,maybe,c@example.org
                D,设备,1,false,sensitive-value
                A,重复,1,false,
                 E,设备,1,false,
                F,,1,true,
                """);

            assertThat(error.errors()).extracting(RowError::row).containsExactly(3, 4, 5, 6, 7, 8);
            assertThat(error.errors().toString()).doesNotContain("sensitive-value", "maybe", "@example.org");
            assertThat(reject(HEADER + ",tenant_id\nA,设备,1,true,1").errors())
                .extracting(RowError::row)
                .containsExactly(1);
            assertThat(count(actor)).isZero();
            assertThat(audit(actor, "FAILURE")).contains("system:asset:import");

            assertThatThrownBy(() -> exchange.importSheet(SheetFormat.XLSX, input("invalid")))
                .isInstanceOfSatisfying(ServiceException.class, failure ->
                    assertThat(failure.getCode()).isEqualTo(ErrorCode.PARAM_INVALID.getCode()));
        });
    }

    @Test
    void rollsBackRowsAndSuccessfulAuditEventsWhenTheLastNumberConflicts() throws Exception {
        withActor(actor -> {
            assertThat(importCsv(HEADER + "\nA,设备,2,false")).isOne();
            var error = reject(HEADER + "\nB,新增,3,true\nA,已存在,4,true");

            assertThat(error.errors()).extracting(RowError::row).containsExactly(3);
            assertThat(count(actor)).isOne();
            assertThat(audit(actor, "SUCCESS")).containsExactlyInAnyOrder("system:asset:create", "system:asset:import");
        });
    }

    @Test
    void exportsMaskedEmailOnlyForVisibleRowsAndProtectsCsvFormulaPrefixes() throws Exception {
        withActor(actor -> {
            assertThat(importCsv(EMAIL + """
                A,=1+1,1,false,alex@example.org
                B,foreign-tenant,2,true,
                C,foreign-user,3,true,
                """)).isEqualTo(3);
            jdbcTemplate.update("update lx_demo_asset set tenant_id = ? where tenant_id = ? and code = 'B'",
                actor.otherTenant(), actor.tenant());
            jdbcTemplate.update("update lx_demo_asset set owner_user_id = ? where tenant_id = ? and code = 'C'",
                actor.user() + 1, actor.tenant());

            var output = new ByteArrayOutputStream();
            assertThat(exchange.exportSheet(SheetFormat.CSV, output)).isOne();

            assertThat(output.toString(StandardCharsets.UTF_8))
                .contains("email", "*", "'=1+1")
                .doesNotContain("alex@example.org", "foreign-user", "foreign-tenant");
            assertThat(audit(actor, "SUCCESS")).contains("system:asset:export");

            actor.removeFieldGrants();
            output.reset();
            assertThat(exchange.exportSheet(SheetFormat.CSV, output)).isOne();
            assertThat(output.toString(StandardCharsets.UTF_8)).doesNotContain("email", "*", "@");
            assertThatThrownBy(() -> importCsv(EMAIL + "Z,设备,1,false,"))
                .isInstanceOfSatisfying(ServiceException.class, failure ->
                    assertThat(failure.getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));
            assertThat(importCsv(HEADER + "\nZ,设备,1,true")).isOne();
        });
    }

    @Test
    void readsAndWritesRealExcelValuesAsTextAndOmitsHiddenColumns() throws Exception {
        var source = new ByteArrayOutputStream();
        TabularData.write(SheetFormat.XLSX, source, List.of(HEADER.split(",")), sink ->
            sink.accept(List.of("000123", "=设备", "23", "true")));
        var output = new ByteArrayOutputStream();

        withActor(actor -> {
            actor.removeFieldGrants();
            assertThat(exchange.importSheet(SheetFormat.XLSX, new ByteArrayInputStream(source.toByteArray()))).isOne();
            assertThat(exchange.exportSheet(SheetFormat.XLSX, output)).isOne();
        });

        var rows = new ArrayList<List<String>>();
        var limits = new SheetLimits(100_000, 3, 5, 128);
        TabularData.read(SheetFormat.XLSX, new ByteArrayInputStream(output.toByteArray()), limits, (index, row) -> rows.add(row));
        assertThat(rows).containsExactly(List.of(HEADER.split(",")), List.of("000123", "=设备", "23", "true"));
    }

    @Test
    void intersectsListAndExportPermissionsForBothRowsAndColumnsInEitherDirection() throws Exception {
        for (String operation : List.of("list", "export")) {
            withActor(actor -> verifyIntersection(actor, operation));
        }
    }

    @Test
    void rechecksTheCurrentOperationGrantIndependentlyOfTheAuthenticatedSnapshot() throws Exception {
        withActor(actor -> {
            jdbcTemplate.update("""
                delete from lx_sys_tenant_resource where tenant_id = ?
                and resource_id in (100012, 100013, 100014, 100015)
                """, actor.tenant());

            assertThatThrownBy(() -> exchange.exportSheet(SheetFormat.CSV, new ByteArrayOutputStream()))
                .isInstanceOf(ServiceException.class);
            assertThatThrownBy(() -> importCsv(HEADER + "\nA,设备,1,false")).isInstanceOf(ServiceException.class);
            assertThat(count(actor)).isZero();
        });
    }

    private void verifyIntersection(BusinessActor actor, String operation) {
        long roleId = IdGenerator.nextId();
        try {
            importCsv(EMAIL + "A,owner,1,true,owner@example.org\nB,other,2,false,other@example.org");
            jdbcTemplate.update("update lx_demo_asset set owner_user_id = ? where tenant_id = ? and code = 'B'",
                actor.user() + 1, actor.tenant());
            jdbcTemplate.update("""
                insert into lx_sys_role(id, tenant_id, role_code, role_name, data_scope)
                values (?, ?, 'OTHER', '宽范围', 'ALL')
                """, roleId, actor.tenant());
            jdbcTemplate.update("insert into lx_sys_user_role(user_id, role_id) values (?, ?)", actor.user(), roleId);
            jdbcTemplate.update("""
                delete from lx_sys_role_resource
                where role_id in (select id from lx_sys_role where tenant_id = ?)
                  and resource_id in (select id from lx_sys_resource where perms = ?)
                """, actor.tenant(), "system:asset:" + operation);
            jdbcTemplate.update("""
                insert into lx_sys_role_resource(role_id, resource_id)
                select ?, id from lx_sys_resource where perms = ?
                """, roleId, "system:asset:" + operation);

            var output = new ByteArrayOutputStream();
            assertThat(exchange.exportSheet(SheetFormat.CSV, output)).isOne();

            assertThat(output.toString(StandardCharsets.UTF_8))
                .contains("owner")
                .doesNotContain("other", "email", "@", "*");
        } finally {
            jdbcTemplate.update("delete from lx_sys_role_resource where role_id = ?", roleId);
            jdbcTemplate.update("delete from lx_sys_user_role where role_id = ?", roleId);
            jdbcTemplate.update("delete from lx_sys_role where id = ?", roleId);
        }
    }

    private void withActor(Consumer<BusinessActor> test) throws Exception {
        try (var actor = new BusinessActor(jdbcTemplate, permissions, "system:asset")) {
            try {
                actor.execute(() -> test.accept(actor));
            } finally {
                jdbcTemplate.update("delete from lx_demo_asset where tenant_id in (?, ?)", actor.tenant(), actor.otherTenant());
                jdbcTemplate.update("delete from lx_sys_audit_outbox where tenant_id = ?", actor.tenant());
            }
        }
    }

    private int count(BusinessActor actor) {
        return jdbcTemplate.queryForObject("select count(*) from lx_demo_asset where tenant_id = ?", Integer.class, actor.tenant());
    }

    private List<String> audit(BusinessActor actor, String result) {
        return jdbcTemplate.queryForList("""
            select event_json->>'operation' from lx_sys_audit_outbox where tenant_id = ? and event_json->>'outcome' = ?
            """, String.class, actor.tenant(), result);
    }

    private AssetImportRejected reject(String csv) {
        return catchThrowableOfType(AssetImportRejected.class, () -> importCsv(csv));
    }

    private int importCsv(String csv) {
        return exchange.importSheet(SheetFormat.CSV, input(csv));
    }

    private ByteArrayInputStream input(String csv) {
        return new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8));
    }
}
