# sspOffer 快速开始

在包含 pom.xml 的目录运行。需要 Java 17、Maven 和 Node.js 20。

最省事的方式：

```bash
./scripts/start.sh
```

也可以手动分两个终端启动：

```bash
mvn spring-boot:run
```

另开一个终端运行。

```bash
cd frontend
npm ci
npm run dev
```

访问 [本地首页](http://localhost:5173)。后端默认使用 8080，数据位于后端启动目录的 data/。首次使用空库时会载入示例面经和算法题。

- 基础模式无需密钥，支持浏览和录入面经、管理简历和投递。
- AI 模式在后端终端设置 LLM_API_KEY 或 DEEPSEEK_API_KEY 后启动。接入兼容服务时同时设置 LLM_BASE_URL 和 LLM_MODEL。场景专用模型可通过 LLM_QUESTION_MODEL、LLM_CHAT_MODEL 和 LLM_REPLAY_MODEL 覆盖。
- 图片 OCR 可单独设置 ZHIPU_OCR_API_KEY。已有 ZHIPU_API_KEY 配置继续兼容原先的对话回退和 Embedding 选择。
- 配置 application-local.yml 时，启动参数加上 -Dspring-boot.run.profiles=local。项目通过进程环境读取环境变量。
- 本地数据管理建议绑定回环地址。需要开启管理员密码时设置 APP_ADMIN_PASSWORD。

从首页进入 AI 面试模拟，可直接生成题单，或填写目标公司并上传简历。选题作答后使用结束会话按钮生成报告。面经库中的“提交面经”会触发检索索引，复盘页保存的是个人记录。
