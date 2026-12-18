package com.lucidx.test.support.tenant;

import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 多租户隔离三断言模板：生成器为每个业务域产出对应子类，只需要实现四个钩子。
 *
 * <p>为什么是三条而不是一条：只测「读隔离」会漏掉「写串租户」——后者更严重，
 * 而且单租户场景下完全正常，人工验收极难发现。</p>
 *
 * <p>钩子实现必须走真实业务链路（Controller/Service → 拦截器 → 数据库），
 * 不得绕过 MyBatis-Plus 拦截器直接拼 SQL，否则等于没测（设计 6.4 红线）。</p>
 */
public abstract class TenantIsolationTestSupport {

    /**
     * 测试租户 A
     */
    protected final LxTenant tenantA = LxTenant.of(9001L, "tenant-a", IsolationMode.ROW, 0L);

    /**
     * 测试租户 B
     */
    protected final LxTenant tenantB = LxTenant.of(9002L, "tenant-b", IsolationMode.ROW, 0L);

    /**
     * 平台全租户只读视图
     */
    protected final LxTenant platformWide = LxTenant.platformWide(9000L, "platform", 0L);

    /**
     * 以指定租户身份写入一条记录；实现方必须让租户拦截器生效。
     */
    protected abstract void writeAs(LxTenant tenant, long id);

    /**
     * 以指定租户身份统计可见记录数。
     */
    protected abstract long countVisibleAs(LxTenant tenant);

    /**
     * 平台全租户视图下的可见记录数。
     */
    protected abstract long countVisiblePlatformWide();

    /**
     * 平台视图下按主键查这条记录实际落在哪个租户；查不到返回 null。
     */
    protected abstract Long tenantIdOf(long id);

    @Test
    @DisplayName("租户A写入的数据_租户B查询为空")
    void tenantBShouldNotSeeTenantAData() {
        long id = 910_001L;
        writeAs(tenantA, id);

        assertThat(countVisibleAs(tenantA)).isEqualTo(1L);
        assertThat(countVisibleAs(tenantB)).isZero();
    }

    @Test
    @DisplayName("平台全租户视图_能看到所有租户数据")
    void platformWideShouldSeeAllTenants() {
        long idA = 910_002L;
        long idB = 910_003L;
        writeAs(tenantA, idA);
        writeAs(tenantB, idB);

        assertThat(countVisiblePlatformWide()).isEqualTo(2L);
        assertThat(tenantIdOf(idA)).isEqualTo(tenantA.tenantId());
        assertThat(tenantIdOf(idB)).isEqualTo(tenantB.tenantId());
    }

    @Test
    @DisplayName("跨租户写操作_必须落到当前租户")
    void crossTenantWriteShouldLandOnActingTenant() {
        long id = 910_004L;
        writeAs(tenantB, id);

        assertThat(tenantIdOf(id))
            .as("写入必须落在发起写操作的租户上，而不是上下文里的其他身份")
            .isEqualTo(tenantB.tenantId());
    }
}
