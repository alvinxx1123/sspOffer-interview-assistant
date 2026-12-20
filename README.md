# sspOffer · AI 面试助手

基于 Spring Boot、React 和 LangChain4j 的个人面试训练项目，包含面经入库与检索、简历解析、AI 出题、多轮模拟面试、评分复盘、算法练习，以及 Agent、Skill 和 MCP 扩展能力。

## 本地启动

完整步骤见 [QUICKSTART.md](QUICKSTART.md)。需要 Java 17、Maven 和 Node.js 20。

```bash
./scripts/start.sh
```

脚本会打包并启动后端，检查 `http://127.0.0.1:8080/api/system/capabilities` 可访问后，再启动前端开发服务器。访问 <http://localhost:5173>。

也可以手动分两个终端启动：

```bash
mvn spring-boot:run
```

```bash
cd frontend && npm ci && npm run dev
```

## 主要流程

1. 在“面经搜索”粘贴文字或上传截图，点击智能识别，核对后提交。保存成功可直接进入“用这篇面经练习”。
2. 在面经详情中管理结构化题目：新增、编辑、删除、收藏、练这题；手工修改的题目会保留，不会被旧字段重新覆盖。
3. 在“简历 + 投递”保存简历和投递记录；简历可设为默认，投递记录可关联简历、部门、岗位。
4. 在“AI 面试模拟”选择已保存简历，或从某条投递记录点击“开始准备”，自动带入公司、部门、岗位、阶段和默认/关联简历。
5. 每场面试会保存配置快照；刷新页面或从历史会话点击“继续”，可恢复当前题目、消息和进度。
6. 每次有效问答写入 `interview_turns`，历史和报告中可按题查看问答记录。
7. 每次有效回答会更新 `learning_progress` 中的主题掌握情况，模拟面试设置页会显示历史薄弱点，下一次出题会把这些薄弱点带入提示词。
8. 模拟结束后自动生成报告；报告失败时可在报告区域或历史会话中重新生成。
9. 结构化题目保存在 `experience_questions`，直接练习不再等待 RAG 索引或重新按公司搜索。
10. RAG 索引会拆分长文本、记录索引版本并重试失败任务；无相关证据时不返回弱相关片段。
11. Skill 触发词、负向触发词和工具权限从 manifest 读取；工具目录统一列出工具范围、权限和风险等级。
12. 模型侧代码执行调用默认拒绝，只有在线 IDE 或 MCP 完成审批后才允许执行。
13. MCP 高风险工具首次调用会返回 `approvalId`；管理员用静态审批令牌调用审批接口后，客户端再用该 `approvalId` 重试。审批绑定身份、工具、参数摘要，只能使用一次并会过期。
14. 可通过 `APP_MCP_CLIENTS=clientA=tokenA,clientB=tokenB` 配置多个 MCP 客户端身份，限流按身份计数。
15. “调试”页面可查看工具目录、Skill 路由原因、待审批 MCP 请求和最近 Agent Trace。Skill 路由原因会同时写入工具助手 Trace。
16. 高风险工具审批记录已持久化到数据库，消费时使用条件更新，保证一次性；服务重启后未过期的审批仍可继续使用。
17. 外部 MCP Client 使用官方 MCP Java SDK（`mcp-core` + Jackson 2 模块），默认关闭；通过 `app.external-mcp.*` 或 `EXTERNAL_MCP_*` 环境变量配置。
18. 官方 MCP SDK 客户端兼容性测试会真实连接本应用的 `/api/mcp`，验证 initialize 与 tools/list；`GET /api/mcp` 按 Streamable HTTP 约定返回 405。
19. 完整报告会附加 `nextPractice` 建议，调试页和报告会展示“下一步练习建议”；旧报告读取时会自动补齐。
20. MCP Inspector CLI 已验证 initialize、tools/list（含 `--strict`）和只读 tools/call；JSON-RPC 成功响应不再输出 `error:null`，工具结果不再输出 schema 不允许的 `title:null` / `text:null`。

## 配置

- 不配置模型密钥时以本地基础模式启动，仍可管理面经、简历、投递记录和算法题。
- 配置 `LLM_API_KEY` 或 `DEEPSEEK_API_KEY` 后启用 AI 模拟面试。
- 使用 OpenAI 兼容服务时设置 `LLM_BASE_URL` 和 `LLM_MODEL`。场景模型可通过 `LLM_QUESTION_MODEL`、`LLM_CHAT_MODEL`、`LLM_REPLAY_MODEL` 单独覆盖。
- 图片 OCR 可单独设置 `ZHIPU_OCR_API_KEY`。远程 Embedding 仍由 `ZHIPU_API_KEY` 控制，避免启用 OCR 时意外切换向量模型。
- 本地数据默认保存到启动目录的 `data/`。需要保护简历、面试历史等个人数据时设置 `APP_ADMIN_PASSWORD`。

## 验证

```bash
mvn test
npm --prefix frontend test
npm --prefix frontend run build
```

## 目录

- `src/main/java`：后端 API、Agent、RAG、Skill、MCP 与评测
- `src/main/resources`：提示词、评测数据与技能包
- `frontend`：React + Vite 界面
- `scripts`：启动与部署脚本
