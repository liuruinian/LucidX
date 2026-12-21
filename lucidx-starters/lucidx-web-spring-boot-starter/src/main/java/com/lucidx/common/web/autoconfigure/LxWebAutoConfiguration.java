package com.lucidx.common.web.autoconfigure;

import com.lucidx.common.web.exception.GlobalExceptionHandler;
import com.lucidx.common.web.filter.TraceIdFilter;
import com.lucidx.common.web.filter.XssFilter;
import com.lucidx.common.web.jackson.FieldProtectionModule;
import com.lucidx.common.web.jackson.LxJacksonCustomizer;
import com.lucidx.common.web.property.LxWebProperties;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.converter.HttpMessageConverters;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * web starter 自动装配。
 *
 * <p>三条守门条件缺一不可：servlet web 环境、类路径有 Spring MVC、开关未关闭。
 * 装配类固定在本包，绝不落到 {@code com.lucidx.system.*} 这类会被业务扫描的包。</p>
 */
@AutoConfiguration(after = JacksonAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({DispatcherServlet.class, OncePerRequestFilter.class})
@ConditionalOnProperty(prefix = "lucidx.web", name = "enabled", matchIfMissing = true)
@EnableConfigurationProperties(LxWebProperties.class)
public class LxWebAutoConfiguration {

	@Bean
	@ConditionalOnMissingBean
	@ConditionalOnProperty(prefix = "lucidx.web.trace", name = "enabled", matchIfMissing = true)
	public TraceIdFilter lxTraceIdFilter(LxWebProperties properties) {
		return new TraceIdFilter(properties.getTrace());
	}

	@Bean
	@ConditionalOnMissingBean
	@ConditionalOnProperty(prefix = "lucidx.web.xss", name = "enabled", matchIfMissing = true)
	public XssFilter lxXssFilter(LxWebProperties properties) {
		return new XssFilter(properties.getXss());
	}

	@Bean
	@ConditionalOnMissingBean
	public GlobalExceptionHandler lxGlobalExceptionHandler() {
		return new GlobalExceptionHandler();
	}

	@Bean
	@ConditionalOnMissingBean
	public JsonMapper lxObjectMapper(LxJacksonCustomizer customizer, FieldProtectionModule protection) {
		JsonMapper.Builder builder = JsonMapper.builder();
		customizer.customize(builder);
		return builder.addModule(protection).build();
	}

	/**
	 * 从应用的 Jackson 3 映射器派生 MVC 转换器，为自定义映射器同样补齐字段保护。
	 * ID 与金额的展示格式只用于 MVC，保留业务客户端原有的数值类型。
	 */
	@Bean
	@ConditionalOnMissingBean(name = "lxMvcJsonConfigurer")
	public WebMvcConfigurer lxMvcJsonConfigurer(JsonMapper mapper, LxJacksonCustomizer customizer,
			FieldProtectionModule protection) {
		JsonMapper.Builder json = mapper.rebuild();
		customizer.customize(json);
		JsonMapper http = json.addModule(protection).build();
		return new WebMvcConfigurer() {
			@Override
			public void configureMessageConverters(HttpMessageConverters.ServerBuilder builder) {
				builder.withJsonConverter(new JacksonJsonHttpMessageConverter(http));
			}
		};
	}

	@Bean
	@ConditionalOnMissingBean
	public FieldProtectionModule lxFieldProtectionModule() {
		return new FieldProtectionModule();
	}

	@Bean
	@ConditionalOnMissingBean
	public com.lucidx.common.web.jackson.LxJacksonCustomizer lxJacksonCustomizer(LxWebProperties properties) {
		return new LxJacksonCustomizer(properties.getJackson());
	}
}
