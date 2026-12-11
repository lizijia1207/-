package com.skyagent.llm;

import com.skyagent.llm.dto.ChatMessage;
import com.skyagent.llm.dto.ChatResponse;
import com.skyagent.llm.dto.ToolDefinition;

import java.util.List;

/**
 * 大模型客户端统一接口。
 * 面向接口编程的好处：ReAct 引擎不绑死某一家厂商，后续切换阿里云百炼、DeepSeek 或本地模型只需换实现类。
 */
public interface LlmClient {

    ChatResponse chat(List<ChatMessage> messages);

    ChatResponse chat(List<ChatMessage> messages, List<ToolDefinition> tools);
}
