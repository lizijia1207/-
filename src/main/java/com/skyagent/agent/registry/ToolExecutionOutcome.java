package com.skyagent.agent.registry;

/**
 * 单次工具执行的统一返回结果。
 * 无论成功还是失败，都会给出可安全发回大模型的 outputJson，避免直接抛异常导致整个对话崩溃。
 */
public record ToolExecutionOutcome(
        boolean success,
        String outputJson,
        String errorMessage
) {
    public static ToolExecutionOutcome ok(String outputJson) {
        return new ToolExecutionOutcome(true, outputJson, null);
    }

    public static ToolExecutionOutcome fail(String errorMessage, String errorJson) {
        return new ToolExecutionOutcome(false, errorJson, errorMessage);
    }
}
