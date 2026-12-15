package com.lucidx.common.orm.tenant;

import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;

import com.baomidou.mybatisplus.extension.plugins.inner.InnerInterceptor;

/**
 * 让 {@link com.lucidx.common.tenant.TenantIgnore} 在运行时生效。
 *
 * <p>MyBatis-Plus 只认自己的 {@code @InterceptorIgnore(tenantLine = "true")}（字符串硬编码，
 * 新增方法常忘加）。LucidX 用带 reason 的注解替代它：本拦截器在 SQL 改写前记下当前 statement，
 * {@link LxTenantLineHandler} 据此决定是否跳过租户条件。</p>
 *
 * <p>它必须是 MyBatis-Plus 内拦截器链的<b>第一个</b>（见自动装配），否则
 * {@code TenantLineInnerInterceptor} 先跑，租户条件已经被拼上。</p>
 *
 * <p>不需要「退出时清理」：每次 SQL 执行前都会覆盖当前 statement，
 * 残留值不会影响下一条 SQL；而按 statement 记录比布尔开关更难泄露。</p>
 */
public class LxTenantIgnoreInnerInterceptor implements InnerInterceptor {

    @Override
    public void beforeQuery(Executor executor, MappedStatement ms, Object parameter, RowBounds rowBounds,
                            ResultHandler resultHandler, BoundSql boundSql) {
        TenantIgnoreStatements.bind(ms);
    }

    @Override
    public void beforeUpdate(Executor executor, MappedStatement ms, Object parameter) {
        TenantIgnoreStatements.bind(ms);
    }
}
