package com.skyagent.agent.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记在 Spring Bean 的方法上，声明该方法是一个可供大模型调用的“工具”。
 * 类比 Spring MVC 的 @GetMapping：启动时会被 ToolRegistry 自动扫描注册。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AgentTool {

    /**
     * 工具唯一名称（建议用英文下划线风格，如 query_dish）。
     * 不填时默认使用 Java 方法名。
     */
    String name() default "";

    /**
     * 工具用途说明（写给大模型看的“使用说明书”）。
     * 描述越清晰，大模型决定什么时候调用它就越准。
     */
    String description();
}
