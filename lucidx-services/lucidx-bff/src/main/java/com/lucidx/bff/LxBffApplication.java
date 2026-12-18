package com.lucidx.bff;

import com.lucidx.bff.config.LxBffProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(LxBffProperties.class)
public class LxBffApplication {

    public static void main(String[] args) {
        SpringApplication.run(LxBffApplication.class, args);
    }
}
