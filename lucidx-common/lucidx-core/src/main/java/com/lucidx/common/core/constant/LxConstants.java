package com.lucidx.common.core.constant;

/**
 * 跨模块共享常量：请求头、JWT claim、MDC key、字典值。
 *
 * <p>任何硬编码的 header 名 / claim 名都必须落在这里，gateway、auth、resource-server 三处必须一致。</p>
 */
public final class LxConstants {

    /**
     * 统一自定义请求头前缀，网关启动时必须剥离客户端伪造的同前缀头
     */
    public static final String HEADER_PREFIX = "X-Lx-";
    /**
     * 链路 ID 请求头
     */
    public static final String HEADER_TRACE_ID = "X-Lx-Trace-Id";
    /**
     * 平台超管代入企业时携带的租户 ID（仅对平台管理员生效）
     */
    public static final String HEADER_TENANT_ID = "X-Tenant-ID";
    /**
     * 超管代入时下游服务看到的真实操作者
     */
    public static final String HEADER_ACTING_BY = "X-Lx-Acting-By";
    /**
     * 服务间内部调用的共享令牌头。
     *
     * <p>网关会剥离所有 {@code X-Lx-*} 头，因此外部客户端无法伪造；
     * 内部接口在此基础上再校验一次令牌，避免绕过网关直连服务端口。</p>
     */
    public static final String HEADER_INTERNAL_TOKEN = "X-Lx-Internal-Token";
    /**
     * MDC key：traceId
     */
    public static final String MDC_TRACE_ID = "traceId";
    /**
     * MDC key：tenantCode
     */
    public static final String MDC_TENANT_CODE = "tenantCode";
    /**
     * JWT claim：租户 ID
     */
    public static final String CLAIM_TENANT_ID = "tenant_id";
    /**
     * JWT claim：租户编码
     */
    public static final String CLAIM_TENANT_CODE = "tenant_code";
    /**
     * JWT claim：租户隔离模式
     */
    public static final String CLAIM_ISOLATION = "isolation";
    /**
     * JWT claim：权限集合，@PreAuthorize 的唯一判定来源
     */
    public static final String CLAIM_PERMISSIONS = "permissions";
    /**
     * JWT claim：角色集合
     */
    public static final String CLAIM_ROLES = "roles";
    /**
     * JWT claim：租户会话版本，权限变更即递增，旧令牌立刻失效
     */
    public static final String CLAIM_TSV = "tsv";
    /**
     * JWT claim：超管代入时的真实操作者
     */
    public static final String CLAIM_ACTING_BY = "act_by";
    /**
     * 平台租户编码：唯一允许出现 platformWide 视图的租户
     */
    public static final String PLATFORM_TENANT_CODE = "platform";
    /**
     * 角色编码：平台管理员（必须与租户类型联合判定，不能单独使用）
     */
    public static final String ROLE_PLATFORM_ADMIN = "ROLE_ADMIN";
    /**
     * 通用状态：生效
     */
    public static final String STATUS_ACTIVE = "ACTIVE";
    /**
     * 通用状态：停用
     */
    public static final String STATUS_DISABLED = "DISABLED";
    /**
     * 分页默认页码
     */
    public static final int DEFAULT_PAGE_NUM = 1;
    /**
     * 分页默认页大小
     */
    public static final int DEFAULT_PAGE_SIZE = 10;
    /**
     * 分页上限，防止前端传 pageSize=100000 打穿数据库
     */
    public static final int MAX_PAGE_SIZE = 500;

    private LxConstants() {
    }
}
