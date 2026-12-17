package com.lucidx.bff;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import com.lucidx.bff.config.LxBffProperties;

@SpringBootApplication
@EnableConfigurationProperties(LxBffProperties.class)
public class LxBffApplication {

    public static void main(String[] args) {
        SpringApplication.run(LxBffApplication.class, args);
    }
}
