package com.lucidx.common.tenant;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 显式声明「本次查询不受租户拦截器约束」。
 *
 * <p>替代 scoc-service 里字符串硬编码的 {@code @InterceptorIgnore(tenantLine = "true")}：
 * 注解带 reason，且 ArchUnit 规则会强制 Mapper 上的跨租户方法必须标注，
 * 避免新增方法忘加、平台视图静默返回空集。</p>
 *
 * <p>注意：它只豁免 SQL 拼接，<b>不豁免鉴权</b>。</p>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface TenantIgnore {

    Reason value();

    /**
     * 豁免原因，必填——写不出原因，多半说明这个查询本来就不该跨租户。
     */
    enum Reason {

        /**
         * 本身就不带 tenant_id 的全局表（如资源字典、字典项）
         */
        SELF_TABLE,

        /**
         * 全局配置表，平台级数据
         */
        GLOBAL_TABLE,

        /**
         * 显式的跨租户查询：平台视图、租户列表、审计检索
         */
        CROSS_TENANT_QUERY
    }
}
