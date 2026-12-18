package com.lucidx.system.app;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.test.support.container.LxPostgresContainer;
import com.lucidx.system.app.dto.TenantCreateCmd;
import com.lucidx.system.app.dto.TenantPageQuery;
import com.lucidx.system.app.dto.TenantStatusCmd;
import com.lucidx.system.app.dto.TenantUpdateCmd;
import com.lucidx.system.app.service.TenantCommandService;
import com.lucidx.system.app.service.TenantQueryService;
import com.lucidx.system.app.vo.TenantVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 租户域端到端验收（真实 PostgreSQL + 真实 MyBatis-Plus 拦截器链）。
 *
 * <p>只装配 app 与 infrastructure 两层，不启动 Web：这里要验证的是用例与持久化，
 * Controller 的权限注解由 S3-8 的鉴权链路用例覆盖。</p>
 *
 * <p>为什么不用 H2：部分唯一索引、{@code timestamptz}、{@code limit} 语法在 H2 上都与 PG 有差异，
 * 用内存库测出来的"通过"没有意义（设计 6.4 红线）。</p>
 */
@SpringBootTest(classes = TenantServiceIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.flyway.enabled=true",
                "spring.flyway.locations=classpath:db/migration",
                // 独立 schema：与其他容器用例（会 clean 整个 public schema）互不干扰
                "spring.flyway.schemas=lx_tenant_test",
                "spring.flyway.create-schemas=true",
                "spring.datasource.hikari.maximum-pool-size=4",
                // 不连真实 Nacos：容器用例只验证持久化链路，配置应该来自本注解
                "spring.cloud.nacos.config.enabled=false",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.nacos.server-addr=127.0.0.1:1",
                "spring.cloud.nacos.config.import-check.enabled=false",
                "lucidx.tenant.ignore-tables=lx_sys_tenant,lx_sys_resource,lx_sys_role_resource,"
                        + "lx_sys_user_role,lx_sys_tenant_resource,lx_sys_product_package,"
                        + "lx_sys_product_package_resource,lx_sys_dict_type,lx_sys_dict_item,"
                        + "apisix_ak_custom_routes,apisix_openapi_routes"
        })
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("租户域端到端")
class TenantServiceIntegrationTest {

    @SpringBootApplication(scanBasePackages = {
            "com.lucidx.system.app",
            "com.lucidx.system.infrastructure"
    })
    static class TestApplication {
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        PostgreSQLContainer<?> postgres = LxPostgresContainer.get();
        registry.add("spring.datasource.url", () -> postgres.getJdbcUrl() + "&currentSchema=lx_tenant_test");
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
    }

    @Autowired
    private TenantCommandService tenantCommandService;

    @Autowired
    private TenantQueryService tenantQueryService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanTable() {
        // 物理清空：租户表是全局限定表，测试之间不共享任何状态
        jdbcTemplate.execute("truncate table lx_sys_role_scope_organization, lx_sys_role_scope_department, lx_sys_user_department, lx_sys_user_post, lx_sys_department, "
                        + "lx_sys_post, lx_sys_organization, lx_sys_tenant");
    }

    @Test
    @DisplayName("建租户：落在库里、session_version=0、状态 ACTIVE")
    void createShouldPersistWithZeroSessionVersion() {
        long id = tenantCommandService.create(cmd("acme", "ACME 公司"));

        TenantVO detail = tenantQueryService.detail(id);
        assertThat(detail.getTenantCode()).isEqualTo("acme");
        assertThat(detail.getSessionVersion()).isZero();
        assertThat(detail.getStatus()).isEqualTo("ACTIVE");
        assertThat(detail.getTenantType()).isEqualTo("ENTERPRISE");

        assertThat(jdbcTemplate.queryForObject(
                "select session_version from lx_sys_tenant where id = ?", Long.class, id)).isZero();
    }

    @Test
    @DisplayName("编码重复：抛 CONFLICT（数据库部分唯一索引兜底）")
    void duplicateCodeShouldConflict() {
        tenantCommandService.create(cmd("acme", "ACME"));

        assertThatThrownBy(() -> tenantCommandService.create(cmd("acme", "ACME 二号")))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.CONFLICT.getCode());
    }

    @Test
    @DisplayName("停用后 session_version +1，再启用 +2；重复停用不再递增")
    void disableShouldBumpSessionVersion() {
        long id = tenantCommandService.create(cmd("acme", "ACME"));

        tenantCommandService.changeStatus(status(id, "DISABLED"));
        assertThat(versionOf(id)).isEqualTo(1L);
        assertThat(tenantQueryService.detail(id).getStatus()).isEqualTo("DISABLED");

        tenantCommandService.changeStatus(status(id, "DISABLED"));
        assertThat(versionOf(id)).as("幂等操作不应递增版本").isEqualTo(1L);

        tenantCommandService.changeStatus(status(id, "ACTIVE"));
        assertThat(versionOf(id)).isEqualTo(2L);
    }

    @Test
    @DisplayName("平台租户不允许停用：领域规则在真实链路里生效")
    void platformTenantShouldNotBeDisabled() {
        TenantCreateCmd createCmd = cmd("platform", "平台");
        createCmd.setTenantType("PLATFORM");
        long id = tenantCommandService.create(createCmd);

        assertThatThrownBy(() -> tenantCommandService.changeStatus(status(id, "DISABLED")))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());
        assertThat(versionOf(id)).isZero();
    }

    @Test
    @DisplayName("修改：改名并清空有效期/人数上限")
    void updateShouldOverwriteNullableLimits() {
        long id = tenantCommandService.create(cmd("acme", "ACME"));

        TenantUpdateCmd setLimits = new TenantUpdateCmd();
        setLimits.setId(id);
        setLimits.setTenantName("ACME 集团");
        setLimits.setExpireAt(OffsetDateTime.of(2027, 1, 1, 0, 0, 0, 0, ZoneOffset.ofHours(8)));
        setLimits.setMaxUsers(100);
        tenantCommandService.update(setLimits);

        TenantUpdateCmd clearLimits = new TenantUpdateCmd();
        clearLimits.setId(id);
        clearLimits.setTenantName("ACME 集团");
        tenantCommandService.update(clearLimits);

        TenantVO detail = tenantQueryService.detail(id);
        assertThat(detail.getTenantName()).isEqualTo("ACME 集团");
        assertThat(detail.getExpireAt()).isNull();
        assertThat(detail.getMaxUsers()).isNull();
    }

    @Test
    @DisplayName("删除：物理删除后查不到，编码可被新租户复用")
    void deleteShouldRemoveRowPhysicallyAndFreeTheCode() {
        long id = tenantCommandService.create(cmd("acme", "ACME"));

        tenantCommandService.delete(id);

        assertThatThrownBy(() -> tenantQueryService.detail(id))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.NOT_FOUND.getCode());
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_tenant where id = ?", Long.class, id)).isZero();

        long newId = tenantCommandService.create(cmd("acme", "ACME 重生"));
        assertThat(tenantQueryService.detail(newId).getTenantCode()).isEqualTo("acme");
    }

    @Test
    @DisplayName("联系人信息：新建可写入、编辑可覆盖与清空、域名归一为小写")
    void contactFieldsShouldRoundTripAndNormalize() {
        TenantCreateCmd create = cmd("acme", "ACME 公司");
        create.setContactPerson("张三");
        create.setContactPhone("13800000000");
        create.setBoundDomain("App.ACME.com");
        long id = tenantCommandService.create(create);

        TenantVO detail = tenantQueryService.detail(id);
        assertThat(detail.getContactPerson()).isEqualTo("张三");
        assertThat(detail.getContactPhone()).isEqualTo("13800000000");
        assertThat(detail.getBoundDomain()).isEqualTo("app.acme.com");
        assertThat(detail.getPackageId()).isNull();

        TenantUpdateCmd update = new TenantUpdateCmd();
        update.setId(id);
        update.setTenantName("ACME 公司");
        update.setContactPerson("李四");
        update.setContactPhone("021-12345678");
        update.setBoundDomain("portal.acme.com");
        tenantCommandService.update(update);
        assertThat(tenantQueryService.detail(id).getContactPerson()).isEqualTo("李四");
        assertThat(tenantQueryService.detail(id).getBoundDomain()).isEqualTo("portal.acme.com");

        TenantUpdateCmd clear = new TenantUpdateCmd();
        clear.setId(id);
        clear.setTenantName("ACME 公司");
        tenantCommandService.update(clear);
        assertThat(tenantQueryService.detail(id).getContactPerson()).isEmpty();
        assertThat(tenantQueryService.detail(id).getContactPhone()).isEmpty();
        assertThat(tenantQueryService.detail(id).getBoundDomain()).isEmpty();
    }

    @Test
    @DisplayName("分页与筛选：关键字命中编码/名称/联系人，状态过滤生效")
    void pageShouldFilterByKeywordAndStatus() {
        TenantCreateCmd acme = cmd("acme", "ACME 公司");
        acme.setContactPerson("王五");
        tenantCommandService.create(acme);
        tenantCommandService.create(cmd("globex", "Globex 公司"));
        long disabledId = tenantCommandService.create(cmd("initech", "Initech 公司"));
        tenantCommandService.changeStatus(status(disabledId, "DISABLED"));

        TenantPageQuery query = new TenantPageQuery();
        query.setKeyword("acme");
        PageResult<TenantVO> byKeyword = tenantQueryService.page(query);
        assertThat(byKeyword.total()).isEqualTo(1L);
        assertThat(byKeyword.records().get(0).getTenantCode()).isEqualTo("acme");

        TenantPageQuery byContact = new TenantPageQuery();
        byContact.setKeyword("王五");
        assertThat(tenantQueryService.page(byContact).total()).isEqualTo(1L);

        TenantPageQuery disabledQuery = new TenantPageQuery();
        disabledQuery.setStatus("DISABLED");
        assertThat(tenantQueryService.page(disabledQuery).total()).isEqualTo(1L);

        assertThat(tenantQueryService.page(new TenantPageQuery()).total()).isEqualTo(3L);
    }

    @Test
    @DisplayName("内部契约快照：按编码与按主键都返回认证所需字段")
    void snapshotShouldServeInternalContract() {
        long id = tenantCommandService.create(cmd("acme", "ACME"));

        assertThat(tenantQueryService.snapshotByCode("acme").tenantId()).isEqualTo(id);
        assertThat(tenantQueryService.snapshotById(id).tenantCode()).isEqualTo("acme");
        assertThat(tenantQueryService.snapshotByCode("acme").sessionVersionOrZero()).isZero();

        assertThatThrownBy(() -> tenantQueryService.snapshotByCode("missing"))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.NOT_FOUND.getCode());
    }

    private long versionOf(long id) {
        return tenantQueryService.detail(id).getSessionVersion();
    }

    private static TenantCreateCmd cmd(String code, String name) {
        TenantCreateCmd cmd = new TenantCreateCmd();
        cmd.setTenantCode(code);
        cmd.setTenantName(name);
        return cmd;
    }

    private static TenantStatusCmd status(long id, String status) {
        TenantStatusCmd cmd = new TenantStatusCmd();
        cmd.setId(id);
        cmd.setStatus(status);
        return cmd;
    }
}
