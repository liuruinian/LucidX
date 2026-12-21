// lucidx-codegen:v1 system:asset
package com.lucidx.system.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.app.dto.AssetPageQuery;
import com.lucidx.system.app.dto.AssetSaveCmd;
import com.lucidx.system.app.service.AssetCommandService;
import com.lucidx.system.app.service.AssetQueryService;
import com.lucidx.system.app.service.PermissionQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfSystemProperty(named = "lucidx.testcontainers", matches = "true")
@TestPropertySource(properties = "lucidx.business.asset.enabled=true")
class AssetIntegrationTest extends AbstractPersistenceIntegrationTest {
    private final AssetCommandService commands;

    private final AssetQueryService queries;

    private final PermissionQueryService permissions;

    @Autowired
    AssetIntegrationTest(
        AssetCommandService commands,
        AssetQueryService queries,
        PermissionQueryService permissions
    ) {
        this.commands = commands;
        this.queries = queries;
        this.permissions = permissions;
    }

    @Test
    void enforcesTenantAndSelfIsolationOnReadsAndWritesWithRealPostgres() throws Exception {
        try (var actor = new BusinessActor(jdbcTemplate, permissions, "system:asset")) {
            try {
                actor.execute(() -> verifyCrud(actor));
            } finally {
                jdbcTemplate.update("delete from lx_demo_asset where tenant_id in (?, ?)", actor.tenant(), actor.otherTenant());
            }
        }
    }

    private void verifyCrud(BusinessActor actor) {
        var command = command();
        long id = commands.create(command);
        assertThat(queries.detail(id).code()).isEqualTo("A");
        assertThat(jdbcTemplate.queryForObject(
            "select owner_user_id from lx_demo_asset where tenant_id = ? and id = ?",
            Long.class, actor.tenant(), id
        )).isEqualTo(actor.user());
        assertThatThrownBy(() -> commands.create(command))
            .isInstanceOfSatisfying(ServiceException.class, error -> assertThat(error.getCode()).isEqualTo(ErrorCode.CONFLICT.getCode()));

        var page = new AssetPageQuery();
        page.setCode("A");
        assertThat(queries.page(page).total()).isEqualTo(1);
        command.setCode("B");
        commands.update(id, command);
        assertThat(queries.detail(id).code()).isEqualTo("B");
        assertThat(queries.page(page).records()).isEmpty();

        jdbcTemplate.update("update lx_demo_asset set owner_user_id = ? where id = ?", actor.user() + 1, id);
        assertInaccessible(id, command);
        jdbcTemplate.update(
            "update lx_demo_asset set owner_user_id = ?, tenant_id = ? where id = ?",
            actor.user(), actor.otherTenant(), id
        );
        assertInaccessible(id, command);

        long own = commands.create(command);
        commands.delete(own);
        assertThat(queries.page(new AssetPageQuery()).total()).isZero();
        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_demo_asset where id = ?", Long.class, id)).isOne();
    }

    private void assertInaccessible(long id, AssetSaveCmd command) {
        assertThat(queries.page(new AssetPageQuery()).total()).isZero();
        assertThatThrownBy(() -> queries.detail(id)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> commands.update(id, command)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> commands.delete(id)).isInstanceOf(ServiceException.class);
    }

    @Test
    void sensitiveValuesRequireWritePermissionAndAreMaskedOrHiddenOnRead() throws Exception {
        try (var actor = new BusinessActor(jdbcTemplate, permissions, "system:asset")) {
            try {
                actor.execute(() -> verifyFields(actor));
            } finally {
                jdbcTemplate.update("delete from lx_demo_asset where tenant_id = ?", actor.tenant());
            }
        }
    }

    private void verifyFields(BusinessActor actor) {
        var command = command();
        String original = "x@y.co";
        command.setEmail(original);
        long id = commands.create(command);
        assertThat(queries.detail(id).email()).contains("*").isNotEqualTo(original);

        var patch = command();
        commands.update(id, patch);
        assertThat(jdbcTemplate.queryForObject(
            "select email from lx_demo_asset where id = ?", String.class, id
        )).isEqualTo(original);
        actor.removeFieldGrants();
        assertThat(queries.detail(id).email()).isNull();
        patch.setEmail(null);
        assertThatThrownBy(() -> commands.update(id, patch))
            .isInstanceOfSatisfying(ServiceException.class, error -> assertThat(error.getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));
        assertThatThrownBy(() -> commands.create(command)).isInstanceOf(ServiceException.class);
    }

    private AssetSaveCmd command() {
        var command = new AssetSaveCmd();
        command.setCode("A");
        command.setName("A");
        command.setQuantity(1);
        command.setEnabled(true);
        return command;
    }
}
