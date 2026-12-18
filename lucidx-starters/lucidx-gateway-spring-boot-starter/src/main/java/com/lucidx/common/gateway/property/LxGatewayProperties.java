package com.lucidx.common.gateway.property;

import com.lucidx.common.core.constant.LxConstants;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 网关 starter 配置，前缀 {@code lucidx.gateway}。
 *
 * <p>路由定义不在这里：走 SCG 标准的 {@code spring.cloud.gateway.routes[...]}，
 * 由 Nacos 配置下发并通过 {@code RefreshRoutesEvent} 热更新。</p>
 */
@ConfigurationProperties(prefix = "lucidx.gateway")
public class LxGatewayProperties {

    private final Sanitize sanitize = new Sanitize();
    private final Gray gray = new Gray();
    /**
     * 总开关
     */
    private boolean enabled = true;
    /**
     * 租户请求头，限流与灰度都基于它
     */
    private String tenantHeader = LxConstants.HEADER_TENANT_ID;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getTenantHeader() {
        return tenantHeader;
    }

    public void setTenantHeader(String tenantHeader) {
        this.tenantHeader = tenantHeader;
    }

    public Sanitize getSanitize() {
        return sanitize;
    }

    public Gray getGray() {
        return gray;
    }

    /**
     * 请求头净化：剥离客户端伪造的 X-Lx-* 与租户头。
     */
    public static class Sanitize {

        /**
         * 是否启用剥离
         */
        private boolean enabled = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    /**
     * 灰度标记：按租户映射或按比例打标，结果写入下游请求头。
     */
    public static class Gray {

        /**
         * 是否启用灰度标记
         */
        private boolean enabled = true;

        /**
         * 下发的灰度标记头
         */
        private String header = "X-Lx-Gray";

        /**
         * 显式指定某些租户的灰度标记
         */
        private Map<String, String> tenantTags = new LinkedHashMap<>();

        /**
         * 未显式指定时按租户哈希分配的百分比（0=关闭，100=全量）
         */
        private int percentage = 0;

        /**
         * 命中时使用的标记值
         */
        private String defaultTag = "gray";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getHeader() {
            return header;
        }

        public void setHeader(String header) {
            this.header = header;
        }

        public Map<String, String> getTenantTags() {
            return tenantTags;
        }

        public void setTenantTags(Map<String, String> tenantTags) {
            this.tenantTags = tenantTags == null ? new LinkedHashMap<>() : tenantTags;
        }

        public int getPercentage() {
            return percentage;
        }

        public void setPercentage(int percentage) {
            this.percentage = percentage;
        }

        public String getDefaultTag() {
            return defaultTag;
        }

        public void setDefaultTag(String defaultTag) {
            this.defaultTag = defaultTag;
        }
    }
}
