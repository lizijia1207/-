package com.skyagent.agent.registry;

import com.skyagent.llm.dto.ToolDefinition;

import java.lang.reflect.Method;
import java.util.List;

/**
 * 注册中心里保存的单个工具档案：
 * 包含“怎么给大模型介绍它（toolDefinition）”以及“收到调用指令后真正去执行哪个对象的哪个方法”。
 */
public record RegisteredTool(
        String name,
        String description,
        Object targetBean,
        Method invocableMethod,
        List<ParamMeta> params,
        ToolDefinition toolDefinition
) {
    /**
     * 单个方法参数的元信息。
     */
    public record ParamMeta(
            String name,
            String description,
            boolean required,
            Class<?> javaType,
            String jsonType
    ) {
    }
}
