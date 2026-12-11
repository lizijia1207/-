package com.skyagent.agent.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记在 @AgentTool 方法的参数上，描述这个参数的含义和是否必填。
 * 类比 Spring MVC 的 @RequestParam。
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ToolParam {

    /**
     * 参数在 JSON 中的字段名。不填时默认取 Java 方法形参名。
     */
    String name() default "";

    /**
     * 参数含义说明（写给大模型看，告诉它该传什么值）。
     */
    String description();

    /**
     * 是否必填，默认 true。
     */
    boolean required() default true;
}
