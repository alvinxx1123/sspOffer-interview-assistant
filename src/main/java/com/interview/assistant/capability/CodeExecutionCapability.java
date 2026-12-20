package com.interview.assistant.capability;

import com.interview.assistant.model.AgentToolResult;
import com.interview.assistant.service.CodeExecutionService;
import org.springframework.stereotype.Component;

@Component
public class CodeExecutionCapability {

    private final CodeExecutionService codeExecutionService;

    public CodeExecutionCapability(CodeExecutionService codeExecutionService) {
        this.codeExecutionService = codeExecutionService;
    }

    /** 未审批调用默认拒绝，模型工具不能绕过用户确认直接执行。 */
    public AgentToolResult run(String language, String code) {
        return execute(language, code, false);
    }

    /** 只有用户明确点击执行或完成 MCP 审批后才可进入此入口。 */
    public AgentToolResult runApproved(String language, String code) {
        return execute(language, code, true);
    }

    private AgentToolResult execute(String language, String code, boolean approved) {
        if (!approved) {
            return AgentToolResult.error("code_execution", "代码执行需要用户确认或在 MCP 中完成审批。");
        }
        if (code == null || code.isBlank()) {
            return AgentToolResult.error("code_execution", "代码为空，无法执行。");
        }
        String lang = (language == null || language.isBlank()) ? "java" : language.trim();
        CodeExecutionService.ExecutionResult result = codeExecutionService.execute(lang, code, "", true);
        if (result.exitCode() == 0) {
            String out = result.stdout();
            return AgentToolResult.ok("code_execution", out != null && !out.isBlank() ? "执行成功。" : "执行成功，无标准输出。")
                    .withText(out != null && out.length() > 500 ? out.substring(0, 500) + "..." : out)
                    .putData("language", lang)
                    .putData("exitCode", result.exitCode())
                    .putData("stdout", out);
        }
        String err = result.stderr();
        return AgentToolResult.error("code_execution", "执行失败。")
                .withText(err != null ? err : "未知错误")
                .putData("language", lang)
                .putData("exitCode", result.exitCode())
                .putData("stderr", err);
    }
}
