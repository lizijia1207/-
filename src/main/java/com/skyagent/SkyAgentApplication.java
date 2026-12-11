package com.skyagent;

import com.skyagent.config.LlmProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@MapperScan("com.skyagent.mapper")
@EnableConfigurationProperties(LlmProperties.class)
public class SkyAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(SkyAgentApplication.class, args);
    }
}
