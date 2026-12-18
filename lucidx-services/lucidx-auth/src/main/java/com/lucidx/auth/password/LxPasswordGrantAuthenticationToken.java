package com.lucidx.auth.password;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationGrantAuthenticationToken;

import java.util.Map;

/**
 * 密码模式授权令牌（自定义 grant type {@code password}）。
 *
 * <p>SAS 1.5.8 内置只支持 authorization_code / refresh_token / client_credentials / device_code，
 * 密码模式需要自行扩展：本类承载「客户端认证结果 + username/password/tenant_code/scope」。</p>
 */
public class LxPasswordGrantAuthenticationToken extends OAuth2AuthorizationGrantAuthenticationToken {

    /**
     * 自定义 grant type：密码模式
     */
    public static final AuthorizationGrantType PASSWORD_GRANT_TYPE = new AuthorizationGrantType("password");
    public static final String PARAM_USERNAME = "username";
    public static final String PARAM_PASSWORD = "password";
    public static final String PARAM_TENANT_CODE = "tenant_code";
    public static final String PARAM_SCOPES = "scopes";
    /**
     * 签发令牌时写入 JWT 的自定义 claims（同时作为 authorization 属性跨刷新保留）
     */
    public static final String PARAM_CLAIMS = "lx_claims";
    private static final long serialVersionUID = 1L;

    public LxPasswordGrantAuthenticationToken(Authentication clientPrincipal,
                                              Map<String, Object> additionalParameters) {
        super(PASSWORD_GRANT_TYPE, clientPrincipal, additionalParameters);
    }
}
