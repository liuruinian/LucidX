package com.lucidx.common.web.filter;

import com.lucidx.common.web.property.LxWebProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.PathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * XSS 过滤：对查询参数与表单参数做 HTML 转义。
 *
 * <p>边界很清楚：<b>只处理参数，不处理请求体</b>。JSON 接口真正的防 XSS 手段是输出编码
 * （前端用文本插值而不是 v-html），在入口转义 {@code <} 会把合法内容写进库后再也还原不回来。</p>
 *
 * <p>顺序 -200：在 traceId 之后、Spring Security 之前，认证失败时也能拿到已转义的参数。</p>
 */
public class XssFilter extends OncePerRequestFilter implements Ordered {

    public static final int ORDER = -200;

    private final PathMatcher pathMatcher = new AntPathMatcher();

    private final List<String> ignoreUrls;

    public XssFilter(LxWebProperties.Xss properties) {
        this.ignoreUrls = List.copyOf(properties.getIgnoreUrls());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        filterChain.doFilter(new XssRequestWrapper(request), response);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return ignoreUrls.stream().anyMatch(pattern -> pathMatcher.match(pattern, path));
    }

    @Override
    public int getOrder() {
        return ORDER;
    }
}
