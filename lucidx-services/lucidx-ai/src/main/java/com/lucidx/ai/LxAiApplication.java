package com.lucidx.ai;

import com.lucidx.ai.config.AiProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Start the optional AI service. */
@EnableDiscoveryClient
@EnableMethodSecurity
@EnableScheduling
@EnableConfigurationProperties(AiProperties.class)
@SpringBootApplication
public class LxAiApplication {
	public static void main(String[] args) {
		SpringApplication.run(LxAiApplication.class, args);
	}
}
