---
name: code-execution-skill
description: Activate code execution tools only when the user explicitly asks to run, compile, or debug a provided code snippet.
---

# code-execution-skill

## Purpose
把“运行这段代码、编译报错、看 stdout/stderr”这类请求稳定路由到代码执行工具，同时避免普通 Java 八股问题误触发执行。

## When to Use
- 用户明确要求运行、执行、编译代码
- 用户粘贴代码块并问输出或报错
- 用户询问 stdout、stderr、exitCode

## Workflow
1. 确认用户提供了代码内容。
2. 根据用户描述选择 language，无法判断时默认 java。
3. 调用 runCode。
4. 根据 status、text、data.exitCode 总结执行成功或失败。

## Prompt Addendum
- 只有用户明确要求运行、执行、编译或调试代码时才调用 runCode。
- 如果代码为空，提示用户补充完整代码，不要编造代码。
- 回复时说明 language、exitCode，以及 stdout 或 stderr 的关键内容。
- 不要把工具 JSON 原文整段贴给用户。
