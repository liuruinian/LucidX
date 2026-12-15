package com.lucidx.common.security.jwt;

import com.lucidx.common.security.property.LxSecurityProperties;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * JWT → Authentication：{@code permissions} 直接成为 authorities，{@code roles} 补 {@code ROLE_} 前缀。
 *
 * <p>为什么 permissions 不加前缀：{@code @PreAuthorize("hasAuthority('system:user:create')")}
 * 与统一种子里的 {@code perms} 字符串必须逐字一致——加任何前缀都会让资源树与实际鉴权对不上。</p>
 *
 * <p>这是权限链路的<b>唯一转换点</b>。mock 掉它等于不测鉴权（设计 6.4 红线），因此单测直接用
 * 伪造 JWT 走真实转换。</p>
 */
public class LxJwtAuthenticationConverter implements Converter<Jwt, JwtAuthenticationToken> {

    private static final String ROLE_PREFIX = "ROLE_";

    private final LxSecurityProperties properties;

    public LxJwtAuthenticationConverter(LxSecurityProperties properties) {
        this.properties = properties;
    }

    @Override
    public JwtAuthenticationToken convert(Jwt jwt) {
        Set<GrantedAuthority> authorities = new LinkedHashSet<>();
        for (String permission : readList(jwt, properties.getPermissionsClaim())) {
            if (!permission.isBlank()) {
                authorities.add(new SimpleGrantedAuthority(permission));
            }
        }
        for (String role : readList(jwt, properties.getRolesClaim())) {
            if (role.isBlank()) {
                continue;
            }
            authorities.add(new SimpleGrantedAuthority(
                    role.startsWith(ROLE_PREFIX) ? role : ROLE_PREFIX + role));
        }
        return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
    }

    private List<String> readList(Jwt jwt, String claimName) {
        List<String> values = jwt.getClaimAsStringList(claimName);
        return values == null ? List.of() : values;
    }
}
