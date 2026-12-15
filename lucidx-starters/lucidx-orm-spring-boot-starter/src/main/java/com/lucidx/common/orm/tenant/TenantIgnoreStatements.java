package com.lucidx.common.orm.tenant;

import com.lucidx.common.tenant.TenantIgnore;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 记录「当前正在执行的 Mapper 方法是否声明了 {@link TenantIgnore}」。
 *
 * <p>为什么用「当前 statement」而不是布尔开关：布尔开关依赖拦截器的进入/退出顺序与异常路径，
 * 一旦顺序颠倒或异常没走 finally，就会把「豁免」泄给同一线程的下一条 SQL——那是最严重的一类事故。
 * 这里每次 SQL 执行前直接覆盖当前 statement id，下一条 SQL 执行前必然被重写。</p>
 *
 * <p>判断结果按 statement id 缓存：Mapper 方法加载后不会变化，不必每次反射。</p>
 */
public final class TenantIgnoreStatements {

    private static final ThreadLocal<String> CURRENT_STATEMENT = new ThreadLocal<>();
    private static final ThreadLocal<SqlCommandType> CURRENT_COMMAND_TYPE = new ThreadLocal<>();

    private static final Map<String, Boolean> CACHE = new ConcurrentHashMap<>();

    private TenantIgnoreStatements() {
    }

    public static void bind(MappedStatement statement) {
        CURRENT_STATEMENT.set(statement.getId());
        CURRENT_COMMAND_TYPE.set(statement.getSqlCommandType());
    }

    public static void unbind() {
        CURRENT_STATEMENT.remove();
        CURRENT_COMMAND_TYPE.remove();
    }

    /**
     * 当前 SQL 是否为 SELECT。平台全租户视图只放大读，不放大写。
     */
    public static boolean isSelect() {
        return CURRENT_COMMAND_TYPE.get() == SqlCommandType.SELECT;
    }

    /**
     * 当前 SQL 是否允许跳过租户过滤。
     */
    public static boolean shouldIgnoreCurrent() {
        String statementId = CURRENT_STATEMENT.get();
        return statementId != null && CACHE.computeIfAbsent(statementId, TenantIgnoreStatements::resolve);
    }

    /**
     * 清空缓存与线程上下文（测试用）。
     */
    static void reset() {
        CACHE.clear();
        CURRENT_STATEMENT.remove();
        CURRENT_COMMAND_TYPE.remove();
    }

    private static boolean resolve(String statementId) {
        int lastDot = statementId.lastIndexOf('.');
        if (lastDot <= 0) {
            return false;
        }
        String mapperClassName = statementId.substring(0, lastDot);
        String methodName = statementId.substring(lastDot + 1);
        try {
            Class<?> mapperType = Resources.classForName(mapperClassName);
            if (mapperType.isAnnotationPresent(TenantIgnore.class)) {
                return true;
            }
            for (Method method : mapperType.getMethods()) {
                if (method.getName().equals(methodName) && method.isAnnotationPresent(TenantIgnore.class)) {
                    return true;
                }
            }
        } catch (ClassNotFoundException e) {
            // 解析不到就不豁免：宁可查询被过滤，也不要在无提示的情况下跨租户取数
            return false;
        }
        return false;
    }
}
