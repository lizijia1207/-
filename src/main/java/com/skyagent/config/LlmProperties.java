package com.skyagent.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 阿里云百炼（OpenAI 兼容模式）配置项。
 * 使用 Java 21 record 实现不可变配置绑定，天然规避 Lombok 与高版本 JDK 的注解处理器兼容问题。
 */
@ConfigurationProperties(prefix = "sky.llm")
public record LlmProperties(
        String baseUrl,
        String apiKey,
        String model,
        Double temperature,
        int connectTimeoutMs,
        int readTimeoutMs
) {
}
