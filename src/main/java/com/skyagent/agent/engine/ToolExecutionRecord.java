package com.skyagent.agent.engine;

/**
 * 记录 ReAct 循环中单次工具调用的详细信息，便于排查问题及后续做链路追踪。
 */
public record ToolExecutionRecord(
        int step,
        String toolCallId,
        String toolName,
        String arguments,
        String output,
        boolean success,
        long costMs
) {
}
