package com.skyagent.llm.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * 传给大模型的工具定义（遵循 OpenAI Function Calling JSON Schema 规范）。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ToolDefinition(
        String type,
        FunctionDefinition function
) {
    public static ToolDefinition function(String name, String description, Map<String, Object> parameters) {
        return new ToolDefinition("function", new FunctionDefinition(name, description, parameters));
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record FunctionDefinition(
            String name,
            String description,
            Map<String, Object> parameters
    ) {
    }
}
