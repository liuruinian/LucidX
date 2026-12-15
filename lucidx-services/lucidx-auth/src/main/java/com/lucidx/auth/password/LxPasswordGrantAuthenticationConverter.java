package com.lucidx.auth.password;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.AuthenticationConverter;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 把 {@code grant_type=password} 的 token 请求转换为 {@link LxPasswordGrantAuthenticationToken}。
 *
 * <p>{@code tenant_code} 是 LucidX 扩展参数：用户名只在租户内唯一，不传企业编码无法定位用户。</p>
 */
public class LxPasswordGrantAuthenticationConverter implements AuthenticationConverter {

    @Override
    public Authentication convert(HttpServletRequest request) {
        if (!"password".equals(request.getParameter("grant_type"))) {
            return null;
        }
        Authentication clientPrincipal = SecurityContextHolder.getContext().getAuthentication();
        if (clientPrincipal == null) {
            return null;
        }
        Map<String, Object> additionalParameters = new LinkedHashMap<>();
        additionalParameters.put(LxPasswordGrantAuthenticationToken.PARAM_USERNAME,
                request.getParameter("username"));
        additionalParameters.put(LxPasswordGrantAuthenticationToken.PARAM_PASSWORD,
                request.getParameter("password"));
        additionalParameters.put(LxPasswordGrantAuthenticationToken.PARAM_TENANT_CODE,
                request.getParameter("tenant_code"));
        additionalParameters.put(LxPasswordGrantAuthenticationToken.PARAM_SCOPES, parseScopes(request));
        return new LxPasswordGrantAuthenticationToken(clientPrincipal, additionalParameters);
    }

    private Set<String> parseScopes(HttpServletRequest request) {
        Set<String> scopes = new LinkedHashSet<>();
        String[] values = request.getParameterValues("scope");
        if (values != null) {
            Arrays.stream(values)
                    .filter(value -> value != null && !value.isBlank())
                    .flatMap(value -> Arrays.stream(value.trim().split("\\s+")))
                    .filter(scope -> !scope.isBlank())
                    .forEach(scopes::add);
        }
        return scopes;
    }
}
