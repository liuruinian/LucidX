package com.lucidx.common.logging.logbook;

import org.springframework.util.AntPathMatcher;
import org.springframework.util.PathMatcher;
import org.zalando.logbook.HttpRequest;

import java.util.List;
import java.util.function.Predicate;

/**
 * Logbook 记录条件：命中的路径一律不记录。
 *
 * <p>默认排除健康检查与文档路径——探针每几秒打一次，把它们记下来只会把真正的请求日志淹掉。</p>
 */
public class LxLogbookCondition implements Predicate<HttpRequest> {

    private final PathMatcher pathMatcher = new AntPathMatcher();

    private final List<String> excludePaths;

    public LxLogbookCondition(List<String> excludePaths) {
        this.excludePaths = List.copyOf(excludePaths);
    }

    @Override
    public boolean test(HttpRequest request) {
        String uri = request.getRequestUri();
        return excludePaths.stream().noneMatch(pattern -> pathMatcher.match(pattern, uri));
    }
}
