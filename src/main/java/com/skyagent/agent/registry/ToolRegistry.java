package com.skyagent.agent.registry;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skyagent.agent.annotation.AgentTool;
import com.skyagent.agent.annotation.ToolParam;
import com.skyagent.llm.dto.ToolDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.ReflectionUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 模块 1 核心：工具注册中心。
 *
 * 职责只有三件：
 * 1. 启动时自动扫描 Spring 容器里所有带 @AgentTool 的方法，登记到 Map 里；
 * 2. 根据 Java 方法参数自动拼装给大模型看的“工具说明书（ToolDefinition）”；
 * 3. 大模型要求调用某个工具时，解析 JSON 参数 -> 反射执行 Java 方法 -> 把结果转成 JSON 返回。
 */
@Component
public class ToolRegistry implements SmartInitializingSingleton {

    private static final Logger log = LoggerFactory.getLogger(ToolRegistry.class);

    private final ApplicationContext applicationContext;
    private final ObjectMapper objectMapper;

    /**
     * 工具名 -> 工具档案
     */
    private final Map<String, RegisteredTool> tools = new LinkedHashMap<>();

    public ToolRegistry(ApplicationContext applicationContext, ObjectMapper objectMapper) {
        this.applicationContext = applicationContext;
        this.objectMapper = objectMapper;
    }

    /**
     * 所有 Spring 单例 Bean 创建完毕后，自动执行一次扫描注册。
     */
    @Override
    public void afterSingletonsInstantiated() {
        String[] beanNames = applicationContext.getBeanDefinitionNames();
        for (String beanName : beanNames) {
            Object bean;
            try {
                bean = applicationContext.getBean(beanName);
            } catch (Exception ignored) {
                continue;
            }

            // 如果 Bean 被 @Transactional 等做了动态代理，需要拿到原始类才能读到方法上的注解
            Class<?> targetClass = AopUtils.getTargetClass(bean);
            for (Method method : targetClass.getDeclaredMethods()) {
                AgentTool annotation = AnnotationUtils.findAnnotation(method, AgentTool.class);
                if (annotation == null) {
                    continue;
                }
                registerTool(bean, method, annotation);
            }
        }
        log.info("ToolRegistry 初始化完成，共自动注册 {} 个工具: {}", tools.size(), tools.keySet());
    }

    private void registerTool(Object bean, Method targetMethod, AgentTool annotation) {
        String toolName = StringUtils.hasText(annotation.name())
                ? annotation.name().trim()
                : targetMethod.getName();

        if (tools.containsKey(toolName)) {
            throw new IllegalStateException("检测到重复的 @AgentTool 工具名: " + toolName);
        }

        // 选出可在目标 Bean（含代理对象）上安全调用的方法
        Method invocableMethod = AopUtils.selectInvocableMethod(targetMethod, bean.getClass());
        ReflectionUtils.makeAccessible(invocableMethod);

        // 读取方法参数元数据，同时拼装 JSON Schema
        List<RegisteredTool.ParamMeta> paramMetas = new ArrayList<>();
        Map<String, Object> properties = new LinkedHashMap<>();
        List<String> requiredParams = new ArrayList<>();

        for (Parameter parameter : targetMethod.getParameters()) {
            ToolParam toolParam = parameter.getAnnotation(ToolParam.class);
            String paramName = (toolParam != null && StringUtils.hasText(toolParam.name()))
                    ? toolParam.name().trim()
                    : parameter.getName();
            String paramDesc = (toolParam != null) ? toolParam.description() : "";
            boolean required = (toolParam == null) || toolParam.required();
            String jsonType = mapJavaTypeToJsonType(parameter.getType());

            paramMetas.add(new RegisteredTool.ParamMeta(
                    paramName, paramDesc, required, parameter.getType(), jsonType
            ));

            Map<String, Object> propSchema = new LinkedHashMap<>();
            propSchema.put("type", jsonType);
            if (StringUtils.hasText(paramDesc)) {
                propSchema.put("description", paramDesc);
            }
            properties.put(paramName, propSchema);

            if (required) {
                requiredParams.add(paramName);
            }
        }

        Map<String, Object> parametersSchema = new LinkedHashMap<>();
        parametersSchema.put("type", "object");
        parametersSchema.put("properties", properties);
        if (!requiredParams.isEmpty()) {
            parametersSchema.put("required", requiredParams);
        }

        ToolDefinition definition = ToolDefinition.function(toolName, annotation.description(), parametersSchema);
        RegisteredTool registered = new RegisteredTool(
                toolName,
                annotation.description(),
                bean,
                invocableMethod,
                List.copyOf(paramMetas),
                definition
        );

        tools.put(toolName, registered);
        log.debug("已注册工具: {} -> {}.{}()", toolName, targetMethod.getDeclaringClass().getSimpleName(), targetMethod.getName());
    }

    /**
     * 获取所有已注册工具的说明书，传给大模型使用。
     */
    public List<ToolDefinition> getToolDefinitions() {
        return tools.values().stream()
                .map(RegisteredTool::toolDefinition)
                .toList();
    }

    public boolean contains(String toolName) {
        return tools.containsKey(toolName);
    }

    public int size() {
        return tools.size();
    }

    /**
     * 统一执行工具：解析参数 -> 校验必填 -> 类型转换 -> 反射调用 -> 序列化结果。
     * 出错时不直接抛 500，而是把错误信息打包成 JSON 返回给大模型，让大模型自己纠错。
     */
    public ToolExecutionOutcome execute(String toolName, String rawArgumentsJson) {
        RegisteredTool tool = tools.get(toolName);
        if (tool == null) {
            return buildFailure("未找到名为 '" + toolName + "' 的工具，当前可用工具: " + tools.keySet());
        }

        JsonNode argsNode;
        try {
            String safeJson = StringUtils.hasText(rawArgumentsJson) ? rawArgumentsJson : "{}";
            argsNode = objectMapper.readTree(safeJson);
            if (argsNode == null || !argsNode.isObject()) {
                return buildFailure("工具参数必须是 JSON 对象格式");
            }
        } catch (Exception e) {
            return buildFailure("工具参数 JSON 解析失败: " + e.getMessage());
        }

        List<RegisteredTool.ParamMeta> paramMetas = tool.params();
        Object[] invokeArgs = new Object[paramMetas.size()];

        for (int i = 0; i < paramMetas.size(); i++) {
            RegisteredTool.ParamMeta meta = paramMetas.get(i);
            JsonNode fieldNode = argsNode.get(meta.name());

            if (fieldNode == null || fieldNode.isNull()) {
                if (meta.required()) {
                    return buildFailure("缺少必填参数: " + meta.name());
                }
                if (meta.javaType().isPrimitive()) {
                    return buildFailure("可选参数 '" + meta.name() + "' 不能定义为基本类型，请改用包装类型");
                }
                invokeArgs[i] = null;
                continue;
            }

            try {
                invokeArgs[i] = objectMapper.treeToValue(fieldNode, meta.javaType());
            } catch (Exception e) {
                return buildFailure("参数 '" + meta.name() + "' 类型转换失败，期望 "
                        + meta.javaType().getSimpleName() + ": " + e.getMessage());
            }
        }

        try {
            Object result = tool.invocableMethod().invoke(tool.targetBean(), invokeArgs);
            String outputJson = serializeResult(result);
            return ToolExecutionOutcome.ok(outputJson);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getTargetException() != null ? e.getTargetException() : e;
            log.warn("工具 [{}] 业务执行异常: {}", toolName, cause.getMessage());
            return buildFailure("工具执行异常: " + cause.getMessage());
        } catch (Exception e) {
            log.error("工具 [{}] 反射调用失败", toolName, e);
            return buildFailure("工具调用失败: " + e.getMessage());
        }
    }

    private String serializeResult(Object result) throws Exception {
        if (result == null) {
            return "{\"result\":\"ok\"}";
        }
        if (result instanceof String str) {
            return str;
        }
        return objectMapper.writeValueAsString(result);
    }

    private ToolExecutionOutcome buildFailure(String errorMessage) {
        try {
            String errorJson = objectMapper.writeValueAsString(Map.of(
                    "success", false,
                    "error", errorMessage
            ));
            return ToolExecutionOutcome.fail(errorMessage, errorJson);
        } catch (Exception e) {
            return ToolExecutionOutcome.fail(errorMessage, "{\"success\":false,\"error\":\"internal error\"}");
        }
    }

    private String mapJavaTypeToJsonType(Class<?> type) {
        if (type == String.class || type.isEnum()) {
            return "string";
        }
        if (type == Integer.class || type == int.class
                || type == Long.class || type == long.class
                || type == Short.class || type == short.class) {
            return "integer";
        }
        if (type == Double.class || type == double.class
                || type == Float.class || type == float.class
                || type == BigDecimal.class) {
            return "number";
        }
        if (type == Boolean.class || type == boolean.class) {
            return "boolean";
        }
        if (type.isArray() || Collection.class.isAssignableFrom(type)) {
            return "array";
        }
        return "object";
    }
}
