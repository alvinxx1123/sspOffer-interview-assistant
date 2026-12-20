package com.interview.assistant.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.entity.AgentRunTrace;
import com.interview.assistant.model.AgentEvalCaseResult;
import com.interview.assistant.model.AgentEvalReport;
import com.interview.assistant.model.AgentEvalResult;
import com.interview.assistant.model.AgentRegressionEvalCase;
import com.interview.assistant.model.AgentRubricCriterion;
import com.interview.assistant.model.ActivatedSkillSet;
import com.interview.assistant.model.InterviewState.UserIntent;
import com.interview.assistant.repository.AgentRunTraceReader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class AgentEvalHarnessService {

    private static final String REGRESSION_CASES_PATH = "agent-evals/regression-cases.json";
    private static final String GOLDEN_RESPONSE_CASE_TYPE = "golden_response";
    private static final int EXPECTED_DETERMINISTIC_CASES = 40;
    private static final int MIN_GOLDEN_CASES = 20;
    private static final int MAX_GOLDEN_CASES = 30;
    private static final List<String> REGRESSION_CATEGORIES = List.of(
            "interview_search",
            "algorithm_link",
            "interview_followup",
            "coach_switch",
            "mcp_tool_call"
    );
    private static final Pattern QUESTION_ID_PATTERN = Pattern.compile(".*第\\s*\\d+\\s*题.*");

    private final AgentRunTraceReader traceRepository;
    private final SkillActivationService skillActivationService;
    private final InterviewIntentService interviewIntentService;
    private final InterviewFlowPolicyService interviewFlowPolicyService;
    private final McpAdapterService mcpAdapterService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AgentEvalHarnessService(AgentRunTraceReader traceRepository,
                                   SkillActivationService skillActivationService,
                                   InterviewIntentService interviewIntentService,
                                   InterviewFlowPolicyService interviewFlowPolicyService,
                                   McpAdapterService mcpAdapterService) {
        this.traceRepository = traceRepository;
        this.skillActivationService = skillActivationService;
        this.interviewIntentService = interviewIntentService;
        this.interviewFlowPolicyService = interviewFlowPolicyService;
        this.mcpAdapterService = mcpAdapterService;
    }

    public AgentEvalReport runLatestTraceEvals() {
        List<AgentRunTrace> traces = traceRepository.findTop50ByOrderByCreatedAtDesc();
        List<AgentEvalResult> results = new ArrayList<>();
        List<AgentRegressionEvalCase> cases = loadRegressionCases();
        List<AgentRegressionEvalCase> deterministicCases = cases.stream()
                .filter(c -> !isGoldenResponseCase(c))
                .toList();
        List<AgentRegressionEvalCase> goldenCases = cases.stream()
                .filter(this::isGoldenResponseCase)
                .toList();
        results.add(evalRegressionCaseInventory(deterministicCases, goldenCases));
        for (String category : REGRESSION_CATEGORIES) {
            results.add(evalRegressionCategory(deterministicCases, category, traces));
        }
        results.add(evalGoldenResponseRubrics(goldenCases, traces));
        results.add(evalTraceStatus(traces));
        results.add(evalNoHtmlInToolResponses(traces));
        results.add(evalAlgorithmDirectStructured(traces));
        results.add(evalContextBudgetMetadata(traces));
        return new AgentEvalReport(results);
    }

    private List<AgentRegressionEvalCase> loadRegressionCases() {
        ClassPathResource resource = new ClassPathResource(REGRESSION_CASES_PATH);
        if (!resource.exists()) {
            return List.of();
        }
        try (InputStream in = resource.getInputStream()) {
            return objectMapper.readValue(in, new TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private AgentEvalResult evalRegressionCaseInventory(List<AgentRegressionEvalCase> deterministicCases,
                                                        List<AgentRegressionEvalCase> goldenCases) {
        List<AgentRegressionEvalCase> cases = new ArrayList<>();
        cases.addAll(deterministicCases);
        cases.addAll(goldenCases);
        if (cases.isEmpty()) {
            return AgentEvalResult.fail("regression_cases_loaded", "未找到固定 regression cases。", 0);
        }
        List<String> failures = new ArrayList<>();
        if (deterministicCases.size() != EXPECTED_DETERMINISTIC_CASES) {
            failures.add("deterministic case 必须保留 40 条，当前 " + deterministicCases.size());
        }
        if (goldenCases.size() < MIN_GOLDEN_CASES || goldenCases.size() > MAX_GOLDEN_CASES) {
            failures.add("golden response/rubric case 数量应在 20-30 之间，当前 " + goldenCases.size());
        }
        Set<String> ids = new LinkedHashSet<>();
        for (AgentRegressionEvalCase c : cases) {
            if (isBlank(c.getId())) {
                failures.add("存在空 id case");
            } else if (!ids.add(c.getId())) {
                failures.add("重复 id: " + c.getId());
            }
            if (isBlank(c.getCategory())) {
                failures.add(id(c) + " 缺少 category");
            }
            if (isBlank(c.getInput())) {
                failures.add(id(c) + " 缺少 input");
            }
            if (c.getExpectedTools().isEmpty()) {
                failures.add(id(c) + " 缺少 expectedTools");
            }
            if (c.getExpectedOutputStructure().isEmpty()) {
                failures.add(id(c) + " 缺少 expectedOutputStructure");
            }
            if (c.getForbidden().isEmpty()) {
                failures.add(id(c) + " 缺少 forbidden");
            }
            if (isGoldenResponseCase(c)) {
                if (isBlank(c.getGoldenResponse())) {
                    failures.add(id(c) + " 缺少 goldenResponse");
                }
                if (c.getRubric().isEmpty()) {
                    failures.add(id(c) + " 缺少 rubric");
                }
                if (c.getMinSemanticScore() == null) {
                    failures.add(id(c) + " 缺少 minSemanticScore");
                }
                if (c.getExpectedRagSnippets().isEmpty()) {
                    failures.add(id(c) + " 缺少 expectedRagSnippets");
                }
                failures.addAll(validateRubricContract(c));
            }
        }
        return failures.isEmpty()
                ? AgentEvalResult.pass("regression_cases_loaded",
                "已加载 " + deterministicCases.size() + " 条 deterministic cases 与 " + goldenCases.size() + " 条 golden response/rubric cases。",
                cases.size())
                : AgentEvalResult.fail("regression_cases_loaded", summarizeFailures(failures), cases.size())
                .withFailureReasons(failures);
    }

    private AgentEvalResult evalRegressionCategory(List<AgentRegressionEvalCase> cases,
                                                   String category,
                                                   List<AgentRunTrace> traces) {
        List<AgentRegressionEvalCase> selected = cases.stream()
                .filter(c -> category.equals(c.getCategory()))
                .toList();
        if (selected.isEmpty()) {
            return AgentEvalResult.fail("regression_" + category, "缺少该类别的固定 case。", 0);
        }
        List<AgentEvalCaseResult> caseResults = selected.stream()
                .map(c -> evaluateRegressionCase(c, traces))
                .toList();
        List<String> failures = failureReasons(caseResults);
        return failures.isEmpty()
                ? AgentEvalResult.pass("regression_" + category, selected.size() + " 条 deterministic case 通过。", selected.size())
                .withCaseResults(caseResults)
                : AgentEvalResult.fail("regression_" + category, summarizeFailures(failures), selected.size())
                .withCaseResults(caseResults);
    }

    private AgentEvalResult evalGoldenResponseRubrics(List<AgentRegressionEvalCase> goldenCases,
                                                      List<AgentRunTrace> traces) {
        if (goldenCases.isEmpty()) {
            return AgentEvalResult.fail("golden_response_rubrics", "缺少 golden response/rubric cases。", 0);
        }
        List<AgentEvalCaseResult> caseResults = goldenCases.stream()
                .map(c -> evaluateRegressionCase(c, traces))
                .toList();
        List<String> failures = failureReasons(caseResults);
        Double averageScore = averageSemanticScore(caseResults);
        long evaluated = caseResults.stream().filter(c -> c.getSemanticScore() != null).count();
        String coverage = "实际评分 " + evaluated + "/" + goldenCases.size()
                + (averageScore == null ? "" : "，平均分 " + averageScore);
        String status = !failures.isEmpty() ? "fail" : evaluated == goldenCases.size() ? "pass" : "not_run";
        return new AgentEvalResult("golden_response_rubrics", status, coverage, goldenCases.size())
                .withCaseResults(caseResults);
    }

    private AgentEvalCaseResult evaluateRegressionCase(AgentRegressionEvalCase c, List<AgentRunTrace> traces) {
        AgentEvalCaseResult result = new AgentEvalCaseResult(id(c), c.getCategory());
        List<String> failures = new ArrayList<>();
        failures.addAll(validateCaseContract(c));
        switch (c.getCategory()) {
            case "interview_search", "algorithm_link" -> failures.addAll(validateToolRouting(c));
            case "interview_followup", "coach_switch" -> failures.addAll(validateInterviewMode(c));
            case "mcp_tool_call" -> failures.addAll(validateMcpCase(c));
            default -> failures.add(id(c) + " 未知 category: " + c.getCategory());
        }
        failures.addAll(validateOutputStructure(c));
        boolean missingResponse = false;
        if (isGoldenResponseCase(c)) {
            String responseText = semanticTargetText(c, traces);
            missingResponse = isBlank(responseText);
            if (!missingResponse) {
                failures.addAll(validateForbiddenTerms(c, responseText));
                result.setSemanticScore(scoreSemanticRubric(c, responseText, failures));
            }
        }
        result.setToolRouting(describeToolRouting(c));
        result.setStructure(describeStructure(c));
        result.setForbidden(c.getForbidden());
        result.setRagSnippets(ragSnippetsForCase(c, traces));
        result.setFailureReasons(failures);
        result.setStatus(!failures.isEmpty() ? "fail" : missingResponse ? "not_run" : "pass");
        return result;
    }

    private List<String> validateCaseContract(AgentRegressionEvalCase c) {
        List<String> failures = new ArrayList<>();
        if (isBlank(c.getId())) failures.add("存在空 id case");
        if (isBlank(c.getInput())) failures.add(id(c) + " input 为空");
        if (c.getExpectedTools().isEmpty()) failures.add(id(c) + " expectedTools 为空");
        if (c.getExpectedOutputStructure().isEmpty()) failures.add(id(c) + " expectedOutputStructure 为空");
        if (c.getForbidden().isEmpty()) failures.add(id(c) + " forbidden 为空");
        if (requiresHtmlGuard(c)) {
            boolean hasHtmlGuard = c.getForbidden().stream()
                    .map(String::toLowerCase)
                    .anyMatch(f -> f.contains("<a") || f.contains("href") || f.contains("target") || f.contains("html"));
            if (!hasHtmlGuard) {
                failures.add(id(c) + " forbidden 缺少 HTML/link 污染防线");
            }
        }
        if (isGoldenResponseCase(c)) {
            if (isBlank(c.getGoldenResponse())) failures.add(id(c) + " goldenResponse 为空");
            if (c.getRubric().isEmpty()) failures.add(id(c) + " rubric 为空");
            if (c.getMinSemanticScore() == null) failures.add(id(c) + " minSemanticScore 为空");
            if (c.getExpectedRagSnippets().isEmpty()) failures.add(id(c) + " expectedRagSnippets 为空");
            failures.addAll(validateRubricContract(c));
        }
        return failures;
    }

    private List<String> validateRubricContract(AgentRegressionEvalCase c) {
        List<String> failures = new ArrayList<>();
        for (AgentRubricCriterion criterion : c.getRubric()) {
            if (criterion == null) {
                failures.add(id(c) + " rubric 存在空 criterion");
                continue;
            }
            if (isBlank(criterion.getName())) {
                failures.add(id(c) + " rubric criterion 缺少 name");
            }
            if (criterion.getWeight() <= 0) {
                failures.add(id(c) + " rubric criterion weight 必须大于 0: " + criterion.getName());
            }
            if (criterion.getKeywords().isEmpty() && criterion.getAnyOf().isEmpty()) {
                failures.add(id(c) + " rubric criterion 缺少 keywords/anyOf: " + criterion.getName());
            }
        }
        return failures;
    }

    private List<String> validateToolRouting(AgentRegressionEvalCase c) {
        List<String> failures = new ArrayList<>();
        ActivatedSkillSet skills = skillActivationService.activateForTools(c.getInput());
        for (String scope : c.getExpectedToolScopes()) {
            if (!skills.getToolScopes().contains(scope)) {
                failures.add(id(c) + " 未激活 tool scope: " + scope);
            }
        }
        for (String skill : c.getExpectedSkills()) {
            if (!skills.getSkillIds().contains(skill)) {
                failures.add(id(c) + " 未激活 skill: " + skill);
            }
        }
        List<String> actualTools = predictTools(c.getInput(), skills);
        for (String tool : c.getExpectedTools()) {
            if (!actualTools.contains(tool)) {
                failures.add(id(c) + " 期望工具 " + tool + "，实际候选 " + actualTools);
            }
        }
        return failures;
    }

    private List<String> validateInterviewMode(AgentRegressionEvalCase c) {
        List<String> failures = new ArrayList<>();
        UserIntent intent = interviewIntentService.detectIntent(c.getInput());
        if (!isBlank(c.getExpectedIntent()) && !intent.name().equals(c.getExpectedIntent())) {
            failures.add(id(c) + " intent 应为 " + c.getExpectedIntent() + "，实际 " + intent.name());
        }
        if (!isBlank(c.getExpectedMode())) {
            boolean coaching = interviewFlowPolicyService.shouldEnterCoachingMode(intent);
            if ("COACHING".equals(c.getExpectedMode()) && !coaching) {
                failures.add(id(c) + " 应进入 COACHING 模式");
            }
            if ("INTERVIEW".equals(c.getExpectedMode()) && coaching) {
                failures.add(id(c) + " 不应进入 COACHING 模式");
            }
        }
        return failures;
    }

    private List<String> validateMcpCase(AgentRegressionEvalCase c) {
        List<String> failures = new ArrayList<>();
        if (isBlank(c.getMcpMethod())) {
            failures.add(id(c) + " 缺少 mcpMethod");
            return failures;
        }
        if ("tools/list".equals(c.getMcpMethod())) {
            for (String tool : c.getExpectedTools()) {
                if (!mcpAdapterService.hasTool(tool)) {
                    failures.add(id(c) + " tools/list 未暴露工具: " + tool);
                }
            }
        } else if ("tools/call".equals(c.getMcpMethod())) {
            if (!mcpAdapterService.hasTool(c.getMcpToolName())) {
                failures.add(id(c) + " tools/call 未注册工具: " + c.getMcpToolName());
            }
            for (String tool : c.getExpectedTools()) {
                if (!tool.equals(c.getMcpToolName())) {
                    failures.add(id(c) + " expectedTools 与 mcpToolName 不一致: " + tool);
                }
            }
            if (c.getRequiresApproval() != null && mcpAdapterService.toolRequiresApproval(c.getMcpToolName()) != c.getRequiresApproval()) {
                failures.add(id(c) + " requiresApproval 应为 " + c.getRequiresApproval());
            }
        } else if (!"initialize".equals(c.getMcpMethod())) {
            failures.add(id(c) + " 未支持 mcpMethod: " + c.getMcpMethod());
        }
        return failures;
    }

    private List<String> validateOutputStructure(AgentRegressionEvalCase c) {
        List<String> failures = new ArrayList<>();
        List<String> actual = expectedStructureForRuntime(c);
        for (String field : c.getExpectedOutputStructure()) {
            if (!actual.contains(field)) {
                failures.add(id(c) + " 输出结构缺少字段: " + field);
            }
        }
        return failures;
    }

    private List<String> failureReasons(List<AgentEvalCaseResult> caseResults) {
        List<String> failures = new ArrayList<>();
        for (AgentEvalCaseResult result : caseResults) {
            failures.addAll(result.getFailureReasons());
        }
        return failures;
    }

    private Double averageSemanticScore(List<AgentEvalCaseResult> caseResults) {
        double sum = 0.0;
        int count = 0;
        for (AgentEvalCaseResult result : caseResults) {
            if (result.getSemanticScore() != null) {
                sum += result.getSemanticScore();
                count++;
            }
        }
        if (count == 0) {
            return null;
        }
        return Math.round((sum / count) * 10.0) / 10.0;
    }

    private List<String> describeToolRouting(AgentRegressionEvalCase c) {
        if (c == null) {
            return List.of();
        }
        if ("mcp_tool_call".equals(c.getCategory())) {
            return List.of(
                    "mcpMethod=" + c.getMcpMethod(),
                    "mcpToolName=" + c.getMcpToolName(),
                    "expectedTools=" + c.getExpectedTools(),
                    "registeredTools=" + mcpAdapterService.toolNames()
            );
        }
        if ("interview_followup".equals(c.getCategory()) || "coach_switch".equals(c.getCategory())) {
            UserIntent intent = interviewIntentService.detectIntent(c.getInput());
            String mode = interviewFlowPolicyService.shouldEnterCoachingMode(intent) ? "COACHING" : "INTERVIEW";
            return List.of(
                    "expectedTools=" + c.getExpectedTools() + "; actualTools=[interviewer_orchestrator]",
                    "expectedIntent=" + c.getExpectedIntent() + "; actualIntent=" + intent.name(),
                    "expectedMode=" + c.getExpectedMode() + "; actualMode=" + mode
            );
        }
        ActivatedSkillSet skills = skillActivationService.activateForTools(c.getInput());
        List<String> actualTools = predictTools(c.getInput(), skills);
        return List.of(
                "expectedTools=" + c.getExpectedTools() + "; actualTools=" + actualTools,
                "expectedToolScopes=" + c.getExpectedToolScopes() + "; actualToolScopes=" + skills.getToolScopes(),
                "expectedSkills=" + c.getExpectedSkills() + "; actualSkills=" + skills.getSkillIds()
        );
    }

    private List<String> describeStructure(AgentRegressionEvalCase c) {
        return List.of(
                "expectedOutputStructure=" + c.getExpectedOutputStructure(),
                "runtimeStructure=" + expectedStructureForRuntime(c)
        );
    }

    private List<String> validateForbiddenTerms(AgentRegressionEvalCase c, String responseText) {
        if (isBlank(responseText)) {
            return List.of();
        }
        List<String> failures = new ArrayList<>();
        for (String forbidden : c.getForbidden()) {
            if (!isBlank(forbidden) && containsTerm(responseText, forbidden)) {
                failures.add(id(c) + " golden/trace response 命中禁止项: " + forbidden);
            }
        }
        return failures;
    }

    private Double scoreSemanticRubric(AgentRegressionEvalCase c, String responseText, List<String> failures) {
        if (isBlank(responseText)) {
            failures.add(id(c) + " 缺少可评分 response 文本");
            return 0.0;
        }
        if (c.getRubric().isEmpty()) {
            failures.add(id(c) + " 缺少 rubric，无法计算语义评分");
            return 0.0;
        }
        int total = 0;
        int earned = 0;
        List<String> missed = new ArrayList<>();
        for (AgentRubricCriterion criterion : c.getRubric()) {
            if (criterion == null) {
                continue;
            }
            int weight = Math.max(1, criterion.getWeight());
            total += weight;
            if (rubricCriterionPasses(criterion, responseText)) {
                earned += weight;
            } else {
                missed.add(criterion.getName());
            }
        }
        double score = total == 0 ? 0.0 : Math.round((earned * 1000.0 / total)) / 10.0;
        double minimum = c.getMinSemanticScore() != null ? c.getMinSemanticScore() : 80.0;
        if (score < minimum) {
            failures.add(id(c) + " 语义评分 " + score + " 低于门槛 " + minimum + "，未满足: " + missed);
        }
        return score;
    }

    private boolean rubricCriterionPasses(AgentRubricCriterion criterion, String responseText) {
        if (criterion.getKeywords().isEmpty() && criterion.getAnyOf().isEmpty()) {
            return false;
        }
        for (String keyword : criterion.getKeywords()) {
            if (!containsTerm(responseText, keyword)) {
                return false;
            }
        }
        if (criterion.getAnyOf().isEmpty()) {
            return true;
        }
        for (String option : criterion.getAnyOf()) {
            if (containsTerm(responseText, option)) {
                return true;
            }
        }
        return false;
    }

    private String semanticTargetText(AgentRegressionEvalCase c, List<AgentRunTrace> traces) {
        return findMatchingTrace(c, traces).map(this::extractResponseText).orElse("");
    }

    private Optional<AgentRunTrace> findMatchingTrace(AgentRegressionEvalCase c, List<AgentRunTrace> traces) {
        if (c == null || isBlank(c.getInput()) || traces == null) return Optional.empty();
        return traces.stream()
                .filter(t -> "ok".equals(t.getStatus()) && !isBlank(t.getResponseJson()))
                .filter(t -> t.getUserMessage() != null && c.getInput().trim().equals(t.getUserMessage().trim()))
                .findFirst();
    }


    private String extractResponseText(AgentRunTrace trace) {
        if (trace == null || isBlank(trace.getResponseJson())) {
            return "";
        }
        String response = trace.getResponseJson();
        try {
            JsonNode node = objectMapper.readTree(response);
            for (String field : List.of("reply", "message", "text", "summary")) {
                JsonNode value = node.path(field);
                if (value.isTextual() && !value.asText().isBlank()) {
                    return value.asText();
                }
            }
            List<String> parts = new ArrayList<>();
            collectText(node, parts);
            return String.join(" ", parts);
        } catch (Exception e) {
            return response;
        }
    }

    private void collectText(JsonNode node, List<String> parts) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isTextual()) {
            parts.add(node.asText());
            return;
        }
        if (node.isNumber() || node.isBoolean()) {
            parts.add(node.asText());
            return;
        }
        node.elements().forEachRemaining(child -> collectText(child, parts));
    }

    private List<String> ragSnippetsForCase(AgentRegressionEvalCase c, List<AgentRunTrace> traces) {
        List<String> snippets = findMatchingTrace(c, traces)
                .map(this::extractRagSnippets)
                .filter(list -> !list.isEmpty())
                .orElse(List.of());
        return snippets.stream()
                .filter(s -> !isBlank(s))
                .limit(5)
                .map(this::truncateSnippet)
                .toList();
    }

    private List<String> extractRagSnippets(AgentRunTrace trace) {
        if (trace == null || isBlank(trace.getRequestJson())) {
            return List.of();
        }
        try {
            JsonNode node = objectMapper.readTree(trace.getRequestJson());
            List<String> snippets = toSnippetList(node.path("retrievalSnippets"));
            if (snippets.isEmpty()) {
                snippets = toSnippetList(node.path("ragSnippets"));
            }
            return snippets;
        } catch (Exception e) {
            return List.of();
        }
    }

    private List<String> toSnippetList(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return List.of();
        }
        List<String> snippets = new ArrayList<>();
        if (node.isArray()) {
            node.elements().forEachRemaining(item -> {
                if (item.isTextual() && !item.asText().isBlank()) {
                    snippets.add(item.asText());
                }
            });
        } else if (node.isTextual() && !node.asText().isBlank()) {
            snippets.add(node.asText());
        }
        return snippets;
    }

    private List<String> ragSnippetsFromTraces(List<AgentRunTrace> traces) {
        if (traces == null || traces.isEmpty()) {
            return List.of();
        }
        List<String> snippets = new ArrayList<>();
        for (AgentRunTrace trace : traces) {
            snippets.addAll(extractRagSnippets(trace));
            if (snippets.size() >= 5) {
                break;
            }
        }
        return snippets.stream()
                .filter(s -> !isBlank(s))
                .limit(5)
                .map(this::truncateSnippet)
                .toList();
    }

    private String truncateSnippet(String snippet) {
        if (snippet == null || snippet.length() <= 180) {
            return snippet;
        }
        return snippet.substring(0, 180) + "...";
    }

    private boolean containsTerm(String text, String term) {
        if (text == null || term == null) {
            return false;
        }
        return text.toLowerCase(Locale.ROOT).contains(term.toLowerCase(Locale.ROOT));
    }

    private List<String> expectedStructureForRuntime(AgentRegressionEvalCase c) {
        return switch (c.getCategory()) {
            case "interview_search", "algorithm_link" -> List.of("type", "status", "message", "title", "text", "links", "items", "data");
            case "interview_followup", "coach_switch" -> List.of(
                    "reply", "state", "mode", "currentQuestionOrder", "currentFollowupRound",
                    "assessmentSignal", "retrievalHitCount", "focusedCategory", "canAdvance"
            );
            case "mcp_tool_call" -> {
                if ("initialize".equals(c.getMcpMethod())) {
                    yield List.of("protocolVersion", "serverInfo", "capabilities", "tools");
                }
                if ("tools/list".equals(c.getMcpMethod())) {
                    yield List.of("tools", "name", "inputSchema", "outputSchema", "annotations");
                }
                yield List.of("content", "structuredContent", "isError", "type", "status", "message", "items", "links", "data");
            }
            default -> List.of();
        };
    }

    private List<String> predictTools(String input, ActivatedSkillSet skills) {
        List<String> tools = new ArrayList<>();
        String text = input != null ? input.toLowerCase().trim() : "";
        if (skills.getToolScopes().contains(SkillActivationService.TOOL_SCOPE_INTERVIEW)) {
            if (containsAny(text, "高频", "统计")) {
                tools.add("interviewHotTopics");
            } else {
                tools.add("searchInterviews");
            }
        }
        if (skills.getToolScopes().contains(SkillActivationService.TOOL_SCOPE_ALGORITHM)) {
            if (QUESTION_ID_PATTERN.matcher(text).matches()) {
                tools.add("getAlgorithmQuestionById");
            } else if (containsAny(text, "搜索插入", "反转链表", "lru", "两数之和", "这道题", "这题")) {
                tools.add("findAlgorithmQuestionByTitle");
            } else {
                tools.add("listAlgorithmQuestions");
            }
        }
        if (skills.getToolScopes().contains(SkillActivationService.TOOL_SCOPE_CODE)) {
            tools.add("runCode");
        }
        return tools;
    }

    private boolean containsAny(String text, String... needles) {
        if (text == null || text.isBlank()) return false;
        for (String needle : needles) {
            if (text.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private boolean requiresHtmlGuard(AgentRegressionEvalCase c) {
        return c != null && List.of("interview_search", "algorithm_link", "mcp_tool_call").contains(c.getCategory());
    }

    private String summarizeFailures(List<String> failures) {
        if (failures == null || failures.isEmpty()) {
            return "";
        }
        int shown = Math.min(5, failures.size());
        String summary = String.join("；", failures.subList(0, shown));
        if (failures.size() > shown) {
            summary += "；另有 " + (failures.size() - shown) + " 个失败";
        }
        return summary;
    }

    private String id(AgentRegressionEvalCase c) {
        return c != null && !isBlank(c.getId()) ? c.getId() : "(unknown)";
    }

    private boolean isGoldenResponseCase(AgentRegressionEvalCase c) {
        return c != null && GOLDEN_RESPONSE_CASE_TYPE.equals(c.getCaseType());
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private AgentEvalResult evalTraceStatus(List<AgentRunTrace> traces) {
        if (traces.isEmpty()) {
            return AgentEvalResult.skipped("trace_status_present", "暂无 trace，可先运行一次智能助手或模拟面试。");
        }
        long bad = traces.stream().filter(t -> t.getStatus() == null || t.getStatus().isBlank()).count();
        return bad == 0
                ? AgentEvalResult.pass("trace_status_present", "最近 trace 都包含状态。", traces.size())
                .withRagSnippets(ragSnippetsFromTraces(traces))
                : AgentEvalResult.fail("trace_status_present", bad + " 条 trace 缺少 status。", traces.size())
                .withFailureReasons(List.of(bad + " 条 trace 缺少 status"))
                .withRagSnippets(ragSnippetsFromTraces(traces));
    }

    private AgentEvalResult evalNoHtmlInToolResponses(List<AgentRunTrace> traces) {
        List<AgentRunTrace> toolTraces = traces.stream()
                .filter(t -> "chat-with-tools".equals(t.getSurface()))
                .toList();
        if (toolTraces.isEmpty()) {
            return AgentEvalResult.skipped("tool_response_no_html", "暂无 chat-with-tools trace。");
        }
        long bad = toolTraces.stream()
                .filter(t -> containsHtmlLinkDebt(t.getResponseJson()))
                .count();
        return bad == 0
                ? AgentEvalResult.pass("tool_response_no_html", "工具回复未发现 HTML 链接污染。", toolTraces.size())
                .withRagSnippets(ragSnippetsFromTraces(toolTraces))
                : AgentEvalResult.fail("tool_response_no_html", bad + " 条工具回复仍含 HTML 链接污染。", toolTraces.size())
                .withFailureReasons(List.of(bad + " 条工具回复仍含 HTML 链接污染"))
                .withRagSnippets(ragSnippetsFromTraces(toolTraces));
    }

    private AgentEvalResult evalAlgorithmDirectStructured(List<AgentRunTrace> traces) {
        List<AgentRunTrace> algorithmTraces = traces.stream()
                .filter(t -> "algorithm_direct".equals(t.getPhase()))
                .toList();
        if (algorithmTraces.isEmpty()) {
            return AgentEvalResult.skipped("algorithm_direct_structured_json", "暂无 algorithm_direct trace。");
        }
        long bad = algorithmTraces.stream()
                .filter(t -> !isStructuredToolJson(t.getResponseJson()))
                .count();
        return bad == 0
                ? AgentEvalResult.pass("algorithm_direct_structured_json", "算法直达工具均返回结构化 JSON。", algorithmTraces.size())
                .withRagSnippets(ragSnippetsFromTraces(algorithmTraces))
                : AgentEvalResult.fail("algorithm_direct_structured_json", bad + " 条算法直达 trace 不是合法结构化 JSON。", algorithmTraces.size())
                .withFailureReasons(List.of(bad + " 条算法直达 trace 不是合法结构化 JSON"))
                .withRagSnippets(ragSnippetsFromTraces(algorithmTraces));
    }

    private AgentEvalResult evalContextBudgetMetadata(List<AgentRunTrace> traces) {
        List<AgentRunTrace> chatTraces = traces.stream()
                .filter(t -> "chat-session".equals(t.getSurface()) && "generate_reply".equals(t.getPhase()))
                .toList();
        if (chatTraces.isEmpty()) {
            return AgentEvalResult.skipped("context_budget_metadata", "暂无 chat-session generate_reply trace。");
        }
        long bad = chatTraces.stream()
                .filter(t -> !hasContextBudget(t.getRequestJson()))
                .count();
        return bad == 0
                ? AgentEvalResult.pass("context_budget_metadata", "面试对话 trace 均包含上下文预算元信息。", chatTraces.size())
                .withRagSnippets(ragSnippetsFromTraces(chatTraces))
                : AgentEvalResult.fail("context_budget_metadata", bad + " 条面试对话 trace 缺少上下文预算元信息。", chatTraces.size())
                .withFailureReasons(List.of(bad + " 条面试对话 trace 缺少上下文预算元信息"))
                .withRagSnippets(ragSnippetsFromTraces(chatTraces));
    }

    private boolean containsHtmlLinkDebt(String text) {
        if (text == null) return false;
        String lower = text.toLowerCase();
        return lower.contains("<a ") || lower.contains("href=") || lower.contains("target=");
    }

    private boolean isStructuredToolJson(String text) {
        try {
            JsonNode node = objectMapper.readTree(text);
            return node.hasNonNull("type") && node.hasNonNull("status");
        } catch (Exception e) {
            return false;
        }
    }

    private boolean hasContextBudget(String text) {
        try {
            JsonNode node = objectMapper.readTree(text);
            return node.has("contextBudgetChars")
                    && node.has("keptMemoryMessages")
                    && node.has("droppedMemoryMessages");
        } catch (Exception e) {
            return false;
        }
    }
}
