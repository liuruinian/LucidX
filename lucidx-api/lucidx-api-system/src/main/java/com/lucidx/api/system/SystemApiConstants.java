package com.lucidx.api.system;

/**
 * 服务名与内部接口路径前缀。
 *
 * <p>内部接口统一挂在 {@code /internal/**} 下，网关路由不转发该前缀；
 * 服务侧再加一层 {@code X-Lx-Internal-Token} 校验，防止绕过网关直连端口。</p>
 */
public final class SystemApiConstants {

    /**
     * Nacos 注册的服务名，Feign 与网关路由必须一致
     */
    public static final String SERVICE_NAME = "lucidx-system";
    /**
     * 内部调用路径前缀：外部不可达，仅供服务间契约使用
     */
    public static final String INTERNAL_PREFIX = "/internal/system";

    private SystemApiConstants() {
    }
}
