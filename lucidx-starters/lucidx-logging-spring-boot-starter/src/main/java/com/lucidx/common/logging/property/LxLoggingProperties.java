package com.lucidx.common.logging.property;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 日志 starter 配置，前缀 {@code lucidx.logging}。
 */
@ConfigurationProperties(prefix = "lucidx.logging")
public class LxLoggingProperties {

    private final Logbook logbook = new Logbook();
    /**
     * 总开关
     */
    private boolean enabled = true;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Logbook getLogbook() {
        return logbook;
    }

    /**
     * Logbook 出入参日志配置。
     */
    public static class Logbook {

        /**
         * 是否启用 Logbook
         */
        private boolean enabled = true;

        /**
         * 是否记录请求/响应体；默认关闭——登录、改密接口的 body 是明文口令
         */
        private boolean includeBody = false;

        /**
         * 不记录日志的路径（Ant 风格）：健康检查、探活、接口文档
         */
        private List<String> excludePaths = new ArrayList<>(List.of(
            "/actuator/**",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/favicon.ico"));

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public boolean isIncludeBody() {
            return includeBody;
        }

        public void setIncludeBody(boolean includeBody) {
            this.includeBody = includeBody;
        }

        public List<String> getExcludePaths() {
            return excludePaths;
        }

        public void setExcludePaths(List<String> excludePaths) {
            this.excludePaths = excludePaths == null ? new ArrayList<>() : excludePaths;
        }
    }
}
