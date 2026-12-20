package com.interview.assistant.controller;
import com.interview.assistant.entity.InterviewChatSession;
import com.interview.assistant.entity.InterviewExperience;
import com.interview.assistant.service.InterviewDataService;
import com.interview.assistant.service.InterviewAgentService;
import com.interview.assistant.service.InterviewAgentWithToolsService;
import com.interview.assistant.service.InterviewChatService;
import com.interview.assistant.service.ImageParseService;
import com.interview.assistant.service.InterviewCoachingService;
import com.interview.assistant.service.InterviewCoachAgentService;
import com.interview.assistant.service.InterviewScoringAgentService;
import com.interview.assistant.service.ExperienceTextParseService;
import com.interview.assistant.service.ExperienceQuestionService;
import com.interview.assistant.model.AgentRuntimeOptions;
import com.interview.assistant.model.AgentRunState;
import com.interview.assistant.model.AgentStep;
import com.interview.assistant.model.InterviewState;
import com.interview.assistant.model.StructuredAssistantReply;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.json.MappingJacksonValue;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api/interviews")
@CrossOrigin
public class InterviewController {

    private static final Logger log = LoggerFactory.getLogger(InterviewController.class);
    private final InterviewDataService interviewDataService;
    private final InterviewAgentService agentService;
    private final InterviewAgentWithToolsService agentWithToolsService;
    private final InterviewChatService interviewChatService;
    private final ImageParseService imageParseService;
    private final InterviewCoachingService coachingService;
    private final InterviewCoachAgentService coachAgentService;
    private final InterviewScoringAgentService scoringAgentService;
    private final ExperienceTextParseService experienceTextParseService;
    private final ExperienceQuestionService experienceQuestionService;

    public InterviewController(InterviewDataService interviewDataService, InterviewAgentService agentService,
                              InterviewAgentWithToolsService agentWithToolsService,
                              InterviewChatService interviewChatService, ImageParseService imageParseService,
                              InterviewCoachingService coachingService,
                              InterviewCoachAgentService coachAgentService,
                              InterviewScoringAgentService scoringAgentService,
                              ExperienceTextParseService experienceTextParseService,
                              ExperienceQuestionService experienceQuestionService) {
        this.interviewDataService = interviewDataService;
        this.agentService = agentService;
        this.agentWithToolsService = agentWithToolsService;
        this.interviewChatService = interviewChatService;
        this.imageParseService = imageParseService;
        this.coachingService = coachingService;
        this.coachAgentService = coachAgentService;
        this.scoringAgentService = scoringAgentService;
        this.experienceTextParseService = experienceTextParseService;
        this.experienceQuestionService = experienceQuestionService;
    }

    /** 文本面经解析：粘贴原文后提取结构化字段。模型不可用时仍返回规则解析结果。 */
    @PostMapping("/parse-text")
    public ResponseEntity<?> parseExperienceText(@RequestBody Map<String, String> request) {
        String text = request != null ? request.get("text") : null;
        if (text == null || text.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "text 不能为空"));
        }
        try {
            return ResponseEntity.ok(experienceTextParseService.parse(text));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("parseExperienceText failed", e);
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "文本解析失败"));
        }
    }

    /** 一篇面经拆出的题目，供编辑、统计和直接练习。 */
    @GetMapping("/experiences/{id}/questions")
    public ResponseEntity<?> experienceQuestions(@PathVariable Long id) {
        if (interviewDataService.getById(id) == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(experienceQuestionService.list(id));
    }

    /** 直接使用某篇面经练习；传 questionId 时只练这一道题。 */
    @GetMapping("/experiences/{id}/practice")
    public ResponseEntity<?> experiencePractice(@PathVariable Long id,
                                                @RequestParam(required = false) Long questionId) {
        Map<String, Object> payload = experienceQuestionService.buildPracticePayload(id, questionId);
        if (payload == null || payload.isEmpty()) return ResponseEntity.notFound().build();
        if (questionId != null && String.valueOf(payload.getOrDefault("questionText", "")).isBlank()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(payload);
    }

    @PostMapping("/experiences/{id}/questions")
    public ResponseEntity<?> createQuestion(@PathVariable Long id, @RequestBody Map<String, String> body) {
        try {
            return ResponseEntity.ok(experienceQuestionService.create(id,
                    body.get("category"), body.get("question"), body.get("answer"), body.get("link")));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/questions/{id}")
    public ResponseEntity<?> updateQuestion(@PathVariable Long id, @RequestBody Map<String, String> body) {
        try {
            return ResponseEntity.ok(experienceQuestionService.update(id,
                    body.get("category"), body.get("question"), body.get("answer"), body.get("link")));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/questions/{id}")
    public ResponseEntity<?> deleteQuestion(@PathVariable Long id) {
        experienceQuestionService.delete(id);
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @PostMapping("/questions/{id}/favorite")
    public ResponseEntity<?> favoriteQuestion(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(experienceQuestionService.toggleFavorite(id));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 图片解析：上传面经截图，大模型提取结构化内容 */
    @PostMapping(value = {"/parse-image", "/parseImage"}, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> parseImage(@RequestParam("image") MultipartFile image) {
        if (image.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "请选择图片"));
        }
        try {
            Map<String, Object> parsed = imageParseService.parseImage(image);
            return ResponseEntity.ok(parsed);
        } catch (Exception e) {
            log.error("parseImage failed", e);
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "图片解析失败"));
        }
    }

    @GetMapping("/companies")
    public ResponseEntity<List<String>> getCompanies() {
        return ResponseEntity.ok(interviewDataService.getAllCompanies());
    }

    @GetMapping("/companies/{company}/departments")
    public ResponseEntity<List<String>> getDepartments(@PathVariable String company) {
        return ResponseEntity.ok(interviewDataService.getDepartmentsByCompany(company));
    }

    @GetMapping("/search")
    public ResponseEntity<List<InterviewExperience>> search(
            @RequestParam String company,
            @RequestParam(required = false) String department) {
        return ResponseEntity.ok(interviewDataService.search(company, department));
    }

    @PostMapping("/questions")
    public ResponseEntity<?> generateQuestions(@RequestBody Map<String, String> request) {
        String company = request != null ? request.get("company") : null;
        String department = request != null ? request.getOrDefault("department", "") : "";
        String resume = request != null ? request.getOrDefault("resume", "") : "";
        String position = request != null ? request.getOrDefault("position", "") : "";
        String stage = request != null ? request.getOrDefault("stage", "") : "";
        try {
            String result = agentService.generateInterviewQuestions(company, department, position, stage, resume);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("generateQuestions failed", e);
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "生成失败，请检查智谱 API 配置"));
        }
    }

    /** 深挖问题 SSE 流式：先推送更细的阶段事件，再流式推送题单文本，最后补发完整结果 */
    @PostMapping(value = "/questions/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter generateQuestionsStream(@RequestBody Map<String, String> request) {
        String company = request != null ? request.get("company") : null;
        String department = request != null ? request.getOrDefault("department", "") : "";
        String resume = request != null ? request.getOrDefault("resume", "") : "";
        String position = request != null ? request.getOrDefault("position", "") : "";
        String stage = request != null ? request.getOrDefault("stage", "") : "";
        SseEmitter emitter = new SseEmitter(120_000L);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        executor.execute(() -> {
            try {
                String result = agentService.generateInterviewQuestionsStreaming(
                        company, department, position, stage, resume,
                        new InterviewAgentService.QuestionStreamCallbacks(
                                step -> {
                                    try {
                                        emitter.send(SseEmitter.event().name("step").data(formatStep(step)));
                                    } catch (IOException e) {
                                        log.warn("SSE send step failed", e);
                                    }
                                },
                                delta -> {
                                    try {
                                        emitter.send(SseEmitter.event().name("delta").data(delta != null ? delta : ""));
                                    } catch (IOException e) {
                                        log.warn("SSE send delta failed", e);
                                    }
                                }
                        )
                );
                emitter.send(SseEmitter.event().name("result").data(result != null ? result : ""));
            } catch (Exception e) {
                log.error("generateQuestionsStream failed", e);
                try {
                    emitter.send(SseEmitter.event().name("error").data(e.getMessage() != null ? e.getMessage() : "生成失败"));
                } catch (IOException ignored) {}
            } finally {
                try {
                    emitter.complete();
                } catch (Exception ignored) {}
                executor.shutdown();
            }
        });
        emitter.onTimeout(() -> {
            executor.shutdownNow();
            emitter.complete();
        });
        emitter.onError(e -> executor.shutdownNow());
        return emitter;
    }

    private String formatStep(InterviewAgentService.QuestionGenerationStep step) {
        if (step == null) return "";
        String title = step.title() != null ? step.title().trim() : "";
        String detail = step.detail() != null ? step.detail().trim() : "";
        if (title.isEmpty()) return detail;
        if (detail.isEmpty()) return title;
        return title + "： " + detail;
    }



    /** 创建面试会话快照，后续每轮只依赖 sessionId 与 turnId。 */
    @PostMapping("/sessions")
    public ResponseEntity<?> createInterviewSession(@RequestBody Map<String, String> request) {
        String sessionId = request != null ? request.get("sessionId") : null;
        String questions = request != null ? request.getOrDefault("questions", "") : "";
        String resume = request != null ? request.getOrDefault("resume", "") : "";
        String company = request != null ? request.getOrDefault("company", "") : "";
        String department = request != null ? request.getOrDefault("department", "") : "";
        String position = request != null ? request.getOrDefault("position", "") : "";
        String stage = request != null ? request.getOrDefault("stage", "") : "";
        String mode = request != null ? request.getOrDefault("mode", "FORMAL") : "FORMAL";
        Long experienceId = null;
        Long questionId = null;
        Long resumeId = null;
        if (request != null && request.get("resumeId") != null && !request.get("resumeId").isBlank()) {
            try {
                resumeId = Long.parseLong(request.get("resumeId"));
            } catch (NumberFormatException ignored) {
                // 忽略无效简历 ID，不阻塞创建会话。
            }
        }
        if (sessionId == null || sessionId.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "sessionId 不能为空"));
        }
        try {
            experienceId = parseOptionalLong(request != null ? request.get("experienceId") : null);
            questionId = parseOptionalLong(request != null ? request.get("questionId") : null);
            if (questionId != null) {
                var question = experienceQuestionService.requireQuestion(questionId, experienceId);
                experienceId = question.getExperienceId();
                questions = experienceQuestionService.formatQuestions(List.of(question));
            }
            InterviewChatSession snapshot = interviewChatService.createSessionSnapshot(sessionId, questions, resume,
                    resumeId, company, department, position, stage, mode, experienceId, questionId);
            MappingJacksonValue wrapper = new MappingJacksonValue(snapshot);
            wrapper.setSerializationView(InterviewChatSession.Views.Detail.class);
            return ResponseEntity.ok(wrapper);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** 逐题问答记录，供复盘页和逐题报告使用。 */
    @GetMapping("/chat-sessions/{sessionId}/turns")
    public ResponseEntity<?> listInterviewTurns(@PathVariable String sessionId) {
        if (interviewChatService.getSession(sessionId) == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(interviewChatService.listTurns(sessionId));
    }

    // --------- 多 Agent：答疑 / 追问 / 教练评分 ---------

    @PostMapping("/coach/answer")
    public ResponseEntity<?> coachAnswer(@RequestBody Map<String, String> request) {
        String question = request != null ? request.getOrDefault("question", "") : "";
        String resume = request != null ? request.getOrDefault("resume", "") : "";
        String company = request != null ? request.getOrDefault("company", "") : "";
        String department = request != null ? request.getOrDefault("department", "") : "";
        if (question.isBlank()) return ResponseEntity.badRequest().body(Map.of("error", "question 不能为空"));
        try {
            String ans = coachAgentService.answerQuestion(question, resume, company, department);
            return ResponseEntity.ok(Map.of("answer", ans));
        } catch (Exception e) {
            log.error("coachAnswer failed", e);
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "答疑失败"));
        }
    }

    @PostMapping("/coach/followups")
    public ResponseEntity<?> coachFollowups(@RequestBody Map<String, String> request) {
        String question = request != null ? request.getOrDefault("question", "") : "";
        String answer = request != null ? request.getOrDefault("answer", "") : "";
        String company = request != null ? request.getOrDefault("company", "") : "";
        String department = request != null ? request.getOrDefault("department", "") : "";
        if (question.isBlank() || answer.isBlank()) return ResponseEntity.badRequest().body(Map.of("error", "question 和 answer 不能为空"));
        try {
            String res = coachAgentService.generateFollowups(question, answer, company, department);
            return ResponseEntity.ok(Map.of("followups", res));
        } catch (Exception e) {
            log.error("coachFollowups failed", e);
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "生成追问失败"));
        }
    }

    @PostMapping("/coach/evaluate")
    public ResponseEntity<?> coachEvaluate(@RequestBody Map<String, String> request) {
        String question = request != null ? request.getOrDefault("question", "") : "";
        String answer = request != null ? request.getOrDefault("answer", "") : "";
        String resume = request != null ? request.getOrDefault("resume", "") : "";
        String company = request != null ? request.getOrDefault("company", "") : "";
        String department = request != null ? request.getOrDefault("department", "") : "";
        if (question.isBlank() || answer.isBlank()) return ResponseEntity.badRequest().body(Map.of("error", "question 和 answer 不能为空"));
        try {
            var eval = scoringAgentService.evaluateAnswer(question, answer, resume, company, department);
            return ResponseEntity.ok(eval);
        } catch (Exception e) {
            log.error("coachEvaluate failed", e);
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "评分失败"));
        }
    }
    @PostMapping("/experiences")
    public ResponseEntity<?> addExperiences(@RequestBody List<InterviewExperience> experiences) {
        log.info("POST /experiences 收到请求, 条数: {}", experiences == null ? 0 : experiences.size());
        if (experiences == null || experiences.isEmpty()) {
            return ResponseEntity.badRequest().body("面经列表不能为空");
        }
        try {
            List<InterviewExperience> saved = interviewDataService.saveAll(experiences);
            log.info("POST /experiences 保存完成: {} 条", saved.size());
            return ResponseEntity.ok(saved);
        } catch (Exception e) {
            log.error("POST /experiences 失败", e);
            throw e;
        }
    }

    @DeleteMapping("/experiences/{id}")
    public ResponseEntity<?> deleteExperience(@PathVariable Long id) {
        try {
            interviewDataService.deleteById(id);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            log.error("DELETE /experiences/{} 失败", id, e);
            throw e;
        }
    }

    @PostMapping("/experiences/delete")
    public ResponseEntity<?> deleteExperiencePost(@RequestBody Map<String, Object> body) {
        Object idObj = body != null ? body.get("id") : null;
        if (idObj == null) return ResponseEntity.badRequest().build();
        Long id = idObj instanceof Number ? ((Number) idObj).longValue() : Long.parseLong(String.valueOf(idObj));
        try {
            interviewDataService.deleteById(id);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            log.error("POST /experiences/delete id={} 失败", id, e);
            throw e;
        }
    }

    @PostMapping("/chat")
    public ResponseEntity<String> chat(@RequestBody Map<String, String> request) {
        String query = request.get("query");
        String company = request.getOrDefault("company", "");
        String department = request.getOrDefault("department", "");
        String result = agentService.chatWithContext(query, company.isEmpty() ? null : company, department.isEmpty() ? null : department);
        return ResponseEntity.ok(result);
    }

    /** 带 Function Calling 的对话：模型可调用面经检索、题库查询、代码执行等工具后回复 */
    @PostMapping("/chat-with-tools")
    public ResponseEntity<?> chatWithTools(@RequestBody Map<String, String> request) {
        String message = request != null ? request.get("message") : null;
        if (message == null || message.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "message 不能为空"));
        }
        try {
            StructuredAssistantReply reply = agentWithToolsService.chat(message);
            return ResponseEntity.ok(reply);
        } catch (Exception e) {
            log.error("chatWithTools failed", e);
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "对话失败"));
        }
    }

    /** 面试深挖问题后的上下文探讨，支持记忆 */
    @PostMapping("/chat-session")
    public ResponseEntity<?> chatSession(@RequestBody Map<String, String> request) {
        String sessionId = request != null ? request.get("sessionId") : null;
        String userMessage = request != null ? request.get("userMessage") : null;
        String questions = request != null ? request.getOrDefault("questions", "") : "";
        String resume = request != null ? request.getOrDefault("resume", "") : "";
        String company = request != null ? request.getOrDefault("company", "") : "";
        String department = request != null ? request.getOrDefault("department", "") : "";
        String turnId = request != null ? request.get("turnId") : null;
        Long experienceId = null;
        Long questionId = null;
        if (sessionId == null || sessionId.isBlank() || userMessage == null || userMessage.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "sessionId 和 userMessage 不能为空"));
        }
        try {
            experienceId = parseOptionalLong(request != null ? request.get("experienceId") : null);
            questionId = parseOptionalLong(request != null ? request.get("questionId") : null);
            if (questionId != null) {
                var question = experienceQuestionService.requireQuestion(questionId, experienceId);
                experienceId = question.getExperienceId();
                String exactQuestion = experienceQuestionService.formatQuestions(List.of(question));
                questions = exactQuestion;
                interviewChatService.bindQuestionReference(sessionId, experienceId, questionId, exactQuestion);
            }
            var result = interviewChatService.chatWithRuntime(
                    turnId,
                    sessionId,
                    userMessage,
                    questions,
                    resume,
                    company,
                    department,
                    runtimeOptions(request)
            );
            return ResponseEntity.ok(runtimeResponse(result));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("chatSession failed", e);
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "对话失败"));
        }
    }

    /** 恢复暂停或等待人工审批的 agent run。approved=true 表示审批通过。 */
    @PostMapping("/chat-session/resume")
    public ResponseEntity<?> resumeChatSession(@RequestBody Map<String, String> request) {
        String traceId = request != null ? request.get("traceId") : null;
        boolean approved = request != null && Boolean.parseBoolean(request.getOrDefault("approved", "false"));
        if (traceId == null || traceId.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "traceId 不能为空"));
        }
        try {
            var result = interviewChatService.resumeRuntime(traceId, approved);
            return ResponseEntity.ok(runtimeResponse(result));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("resumeChatSession failed", e);
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "恢复失败"));
        }
    }

    /** 显式 agent runtime 状态图。 */
    @GetMapping("/chat-session/runtime/graph")
    public ResponseEntity<?> chatSessionRuntimeGraph() {
        return ResponseEntity.ok(interviewChatService.stateGraph());
    }

    /** 查询暂停或等待审批中的 agent run。 */
    @GetMapping("/chat-session/runtime/{traceId}")
    public ResponseEntity<?> chatSessionRuntimeState(@PathVariable String traceId) {
        AgentRunState state = interviewChatService.pendingRunState(traceId);
        if (state == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(state);
    }

    /** 结束当前会话，保存到历史（无消息时也会创建会话记录） */
    @PostMapping("/chat-session/end")
    public ResponseEntity<?> endChatSession(@RequestBody Map<String, String> request) {
        String sessionId = request != null ? request.get("sessionId") : null;
        String questions = request != null ? request.getOrDefault("questions", "") : "";
        String resume = request != null ? request.getOrDefault("resume", "") : "";
        String company = request != null ? request.getOrDefault("company", "") : "";
        String department = request != null ? request.getOrDefault("department", "") : "";
        if (sessionId == null || sessionId.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "sessionId 不能为空"));
        }
        try {
            interviewChatService.endSession(sessionId, questions, resume, company, department);
            return ResponseEntity.ok(Map.of("ok", true));
        } catch (Exception e) {
            log.error("endChatSession failed", e);
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "结束失败"));
        }
    }

    /** 重新生成失败或需要刷新的整场报告。 */
    @PostMapping("/chat-session/report/retry")
    public ResponseEntity<?> retryChatReport(@RequestBody Map<String, String> request) {
        String sessionId = request != null ? request.get("sessionId") : null;
        if (sessionId == null || sessionId.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "sessionId 不能为空"));
        }
        try {
            interviewChatService.retrySessionReport(sessionId);
            return ResponseEntity.ok(Map.of("ok", true));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("retryChatReport failed", e);
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "重新生成失败"));
        }
    }

    /** 历史会话列表（不含消息） */
    @GetMapping("/chat-sessions")
    public ResponseEntity<MappingJacksonValue> listChatSessions() {
        List<InterviewChatSession> list = interviewChatService.listSessions();
        MappingJacksonValue wrapper = new MappingJacksonValue(list);
        wrapper.setSerializationView(InterviewChatSession.Views.List.class);
        return ResponseEntity.ok(wrapper);
    }

    /** 按数据库 id 获取会话（必须在 /chat-sessions/{sessionId} 之前声明，避免路径歧义） */
    @GetMapping("/chat-sessions/by-id/{id}")
    public ResponseEntity<?> getChatSessionById(@PathVariable Long id) {
        InterviewChatSession s = interviewChatService.getSessionById(id);
        if (s == null) {
            return ResponseEntity.notFound().build();
        }
        MappingJacksonValue wrapper = new MappingJacksonValue(s);
        wrapper.setSerializationView(InterviewChatSession.Views.Detail.class);
        return ResponseEntity.ok(wrapper);
    }

    /** 按数据库 id 删除 */
    @DeleteMapping("/chat-sessions/by-id/{id}")
    public ResponseEntity<?> deleteChatSessionById(@PathVariable Long id) {
        try {
            interviewChatService.deleteSessionById(id);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            log.error("deleteChatSessionById failed", e);
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "删除失败"));
        }
    }

    /** 删除历史会话（按 sessionId） */
    @DeleteMapping("/chat-sessions/{sessionId}")
    public ResponseEntity<?> deleteChatSession(@PathVariable String sessionId) {
        try {
            interviewChatService.deleteSession(sessionId);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            log.error("deleteChatSession failed", e);
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage() != null ? e.getMessage() : "删除失败"));
        }
    }

    /** 获取单个会话详情（含消息，按 sessionId） */
    @GetMapping("/chat-sessions/{sessionId}")
    public ResponseEntity<?> getChatSession(@PathVariable String sessionId) {
        InterviewChatSession s = interviewChatService.getSession(sessionId);
        if (s == null) {
            return ResponseEntity.notFound().build();
        }
        MappingJacksonValue wrapper = new MappingJacksonValue(s);
        wrapper.setSerializationView(InterviewChatSession.Views.Detail.class);
        return ResponseEntity.ok(wrapper);
    }

    private Long parseOptionalLong(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("无效的数字 ID: " + value);
        }
    }

    private AgentRuntimeOptions runtimeOptions(Map<String, String> request) {
        AgentRuntimeOptions options = AgentRuntimeOptions.none();
        if (request == null) {
            return options;
        }
        options.setPauseBeforeStep(parseAgentStep(request.get("pauseBeforeStep")));
        String approvalStep = request.getOrDefault("approvalBeforeStep", request.get("approvalRequiredBeforeStep"));
        options.setApprovalRequiredBeforeStep(parseAgentStep(approvalStep));
        options.setApprovalReason(request.get("approvalReason"));
        return options;
    }

    private AgentStep parseAgentStep(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return AgentStep.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("未知 agent step: " + value);
        }
    }

    private Map<String, Object> runtimeResponse(InterviewChatService.ChatRuntimeResult result) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("reply", result.reply() != null ? result.reply() : "");
        out.put("runState", result.runState());
        InterviewState state = result.state();
        out.put("mode", state != null && state.getMode() != null ? state.getMode().name() : null);
        out.put("ended", state != null && state.getMode() == InterviewState.Mode.ENDED);
        AgentRunState runState = result.runState();
        if (runState != null) {
            out.put("traceId", runState.getTraceId());
            out.put("status", runState.getStatus());
            out.put("currentStep", runState.getCurrentStep());
            out.put("resumeStep", runState.getResumeStep());
            out.put("pendingApprovalId", runState.getPendingApprovalId());
        }
        return out;
    }
}
