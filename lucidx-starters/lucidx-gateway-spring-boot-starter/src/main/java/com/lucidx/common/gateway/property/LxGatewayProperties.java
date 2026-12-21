package com.lucidx.common.gateway.property;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.netty.util.NetUtil;
import org.springframework.boot.context.properties.ConfigurationProperties;

import com.lucidx.common.core.constant.LxConstants;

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
     * 保留给下游授权校验的代管请求头
     */
    private String tenantHeader = LxConstants.HEADER_TENANT_ID;

    private List<String> trustedProxies = List.of();

    public List<String> getTrustedProxies() {
        return trustedProxies;
    }

    public void setTrustedProxies(List<String> addresses) {
        trustedProxies = addresses == null ? List.of() : addresses.stream()
            .filter(value -> !value.isBlank())
            .map(value -> {
                var address = NetUtil.createInetAddressFromIpAddressString(value.trim());
                if (address == null) {
                    throw new IllegalArgumentException("trusted-proxies 只允许具体 IP 地址");
                }
                return address.getHostAddress();
            }).distinct().toList();
    }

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
     * 请求头净化，剥离客户端伪造的 X-Lx-*。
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
