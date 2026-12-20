package com.interview.assistant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.capability.CodeExecutionCapability;
import com.interview.assistant.model.AgentToolResult;
import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

@Component
public class CodeExecutionTools {

    private final CodeExecutionCapability codeExecutionCapability;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public CodeExecutionTools(CodeExecutionCapability codeExecutionCapability) {
        this.codeExecutionCapability = codeExecutionCapability;
    }

    @Tool("运行一段代码并返回执行结果摘要。当用户希望「跑一下代码」「执行这段 Java」时调用。language 支持：java, python, go, javascript, cpp。code 为源代码字符串。返回执行成功时的 stdout 或失败时的错误信息。")
    public String runCode(String language, String code) {
        return toJson(codeExecutionCapability.run(language, code));
    }

    private String toJson(AgentToolResult result) {
        return result.toJson(objectMapper);
    }
}
