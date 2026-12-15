package com.lucidx.system.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 口令加密装配。
 *
 * <p>只暴露 {@link PasswordEncoder} 接口，业务代码不直接 new BCrypt：
 * 换算法（argon2 等）时改这一处，且历史哈希可以靠 {@code DelegatingPasswordEncoder} 平滑升级。</p>
 *
 * <p>BCrypt 的强度由默认 10 圈决定；不在这里调低——调低会让离线爆破成本同步下降，
 * 而登录链路的瓶颈通常在数据库而不是哈希计算。</p>
 */
@Configuration(proxyBeanMethods = false)
public class SystemPasswordConfiguration {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
