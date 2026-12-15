package com.lucidx.common.orm.tenant;

import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.orm.property.LxTenantProperties;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.schema.Column;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 租户行级拦截器：给 SQL 自动追加 {@code tenant_id = ?}，插入时自动补列。
 *
 * <p>三个容易踩的点，这里都做成了显式行为：</p>
 * <ol>
 *   <li><b>没有租户上下文时失败而非放行</b>：返回 {@code ignoreTable=false}，让 {@link #getTenantId()}
 *       抛 {@link ErrorCode#TENANT_REQUIRED}。放行等于在没有任何过滤的情况下查全表。</li>
 *   <li><b>平台全租户视图</b>：{@code platformWide} 时只对 SELECT 忽略租户条件；
 *       INSERT/UPDATE/DELETE 仍补当前平台租户，避免写出 NULL 或跨租户改写。</li>
 *   <li><b>表名归一化</b>：SQL 里可能带引号、库名前缀（{@code public.lx_sys_user}），
 *       白名单比对前统一去掉。</li>
 *   <li><b>显式豁免</b>：Mapper 方法标了 {@code @TenantIgnore} 时由
 *       {@link LxTenantIgnoreInnerInterceptor} 记录当前 statement，此处直接放行。</li>
 * </ol>
 */
public class LxTenantLineHandler implements TenantLineHandler {

    private final String tenantIdColumn;

    private final Set<String> ignoreTables;

    public LxTenantLineHandler(LxTenantProperties properties) {
        this.tenantIdColumn = properties.getTenantIdColumn();
        this.ignoreTables = properties.getIgnoreTables().stream()
                .map(LxTenantLineHandler::normalize)
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public Expression getTenantId() {
        LxTenant tenant = TenantContextHolder.getOrNull();
        if (tenant == null) {
            throw missingTenant();
        }
        return new LongValue(tenant.tenantId());
    }

    @Override
    public String getTenantIdColumn() {
        return tenantIdColumn;
    }

    @Override
    public boolean ignoreTable(String tableName) {
        if (TenantIgnoreStatements.shouldIgnoreCurrent()) {
            // 显式声明了 @TenantIgnore 的 Mapper 方法
            return true;
        }
        LxTenant tenant = TenantContextHolder.getOrNull();
        if (tenant != null && tenant.platformWide() && TenantIgnoreStatements.isSelect()) {
            return true;
        }
        return ignoreTables.contains(normalize(tableName));
    }

    @Override
    public boolean ignoreInsert(List<Column> columns, String tenantIdColumn) {
        // 业务方显式写了 tenant_id 时不再覆盖：生成器产出的插入语句不应被静默改写
        return columns.stream().anyMatch(column -> tenantIdColumn.equalsIgnoreCase(column.getColumnName()));
    }

    /**
     * 去掉引号、库名前缀与大小写差异：{@code "public"."lx_sys_user"} → {@code lx_sys_user}。
     */
    static String normalize(String tableName) {
        if (tableName == null) {
            return "";
        }
        String normalized = tableName.replace("\"", "").replace("`", "").trim();
        int dot = normalized.lastIndexOf('.');
        if (dot >= 0) {
            normalized = normalized.substring(dot + 1);
        }
        return normalized.toLowerCase(Locale.ROOT);
    }

    /**
     * 供测试与启动自检使用：当前生效的忽略表清单。
     */
    public Set<String> ignoreTables() {
        return ignoreTables;
    }

    /**
     * 显式拒绝需要在无租户上下文中执行的调用方：把错误暴露在这里，
     * 比让它静默查全表容易排查得多。
     */
    static ServiceException missingTenant() {
        return new ServiceException(ErrorCode.TENANT_REQUIRED,
                "执行 SQL 时没有租户上下文：请确认 TenantContextFilter 已生效，或对该查询显式声明 @TenantIgnore");
    }
}
