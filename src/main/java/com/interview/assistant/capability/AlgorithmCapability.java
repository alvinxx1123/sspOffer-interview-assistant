package com.interview.assistant.capability;

import com.interview.assistant.entity.AlgorithmQuestion;
import com.interview.assistant.model.AgentToolResult;
import com.interview.assistant.repository.AlgorithmQuestionRepository;
import com.interview.assistant.service.AlgorithmProblemSearchService;
import com.interview.assistant.service.LeetcodeSlugMapping;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Random;

@Component
public class AlgorithmCapability {

    private final AlgorithmQuestionRepository algorithmQuestionRepository;
    private final AlgorithmProblemSearchService algorithmProblemSearchService;

    @Value("${app.base-url:}")
    private String appBaseUrl;

    public AlgorithmCapability(AlgorithmQuestionRepository algorithmQuestionRepository,
                               AlgorithmProblemSearchService algorithmProblemSearchService) {
        this.algorithmQuestionRepository = algorithmQuestionRepository;
        this.algorithmProblemSearchService = algorithmProblemSearchService;
    }

    public AgentToolResult list(String difficulty) {
        List<AlgorithmQuestion> list;
        boolean wantOne = (difficulty == null || difficulty.isBlank() || difficulty.contains("算法题") || difficulty.contains("来道题"));
        if (wantOne) {
            list = algorithmQuestionRepository.findAll();
            if (!list.isEmpty()) {
                AlgorithmQuestion one = list.get(new Random().nextInt(list.size()));
                return resultForQuestion(one, "已从本地题库随机抽取一道题。");
            }
        }
        if (difficulty != null && !difficulty.isBlank()) {
            list = algorithmQuestionRepository.findByDifficulty(difficulty.trim().toLowerCase());
        } else {
            list = algorithmQuestionRepository.findAll();
        }
        if (list.isEmpty()) {
            return AgentToolResult.error("algorithm_list", "当前题库暂无题目。可提醒用户到在线 IDE 添加题目。");
        }
        AgentToolResult out = AgentToolResult.ok("algorithm_list", "已找到 " + list.size() + " 道算法题。");
        for (AlgorithmQuestion q : list) {
            out.addItem(Map.of(
                    "id", q.getId(),
                    "title", safe(q.getTitle()),
                    "difficulty", safe(q.getDifficulty())
            ));
        }
        return out;
    }

    public AgentToolResult findByTitle(String title) {
        if (title == null || title.isBlank()) {
            return AgentToolResult.error("algorithm_question", "请提供题目标题或关键词，例如：搜索插入位置、反转链表、LRU缓存。");
        }
        String keyword = title.trim();
        List<AlgorithmQuestion> list = algorithmQuestionRepository.findByTitleContainingIgnoreCase(keyword);
        if (list.isEmpty()) {
            String link = algorithmProblemSearchService.searchProblemLink(keyword).orElse(null);
            if (link != null) {
                link = stripQueryParams(link);
                return externalLinkResult(keyword, link, "该题不在本站题库中，已联网查到原题链接。");
            }
            link = LeetcodeSlugMapping.resolveSlug(keyword)
                    .map(LeetcodeSlugMapping::problemUrl)
                    .orElse(null);
            if (link != null) {
                link = stripQueryParams(link);
                return externalLinkResult(keyword, link, "该题不在本站题库中，已匹配到力扣原题链接。");
            }
            String encoded = URLEncoder.encode(keyword, StandardCharsets.UTF_8);
            String leetcodeSearch = "https://leetcode.cn/problemset/all/?search=" + encoded;
            if (algorithmProblemSearchService.isEnabled()) {
                return externalLinkResult(keyword, leetcodeSearch, "该题不在本站题库中，联网搜索未找到原题页，可在力扣站内继续搜索。");
            }
            return externalLinkResult(keyword, leetcodeSearch, "该题不在本站题库中，可在力扣搜索；如需自动联网查原题链接，请配置 app.algorithm-search。");
        }
        return resultForQuestion(list.get(0), "本地题库已找到该题。");
    }

    public AgentToolResult getById(long questionId) {
        return algorithmQuestionRepository.findById(questionId)
                .map(q -> resultForQuestion(q, "本地题库已找到该题。"))
                .orElseGet(() -> AgentToolResult.error("algorithm_question", "未找到 ID 为 " + questionId + " 的题目。")
                        .putData("questionId", questionId));
    }

    public AgentToolResult resolveQuestionRequest(String userQuery) {
        if (userQuery == null || userQuery.isBlank()) {
            return AgentToolResult.error("algorithm_question", "请说明想练习的题目或直接说“来一道算法题”。");
        }
        String keyword = extractKeyword(userQuery);
        boolean isRandom = (userQuery.matches(".*(给|来|推荐).*(算法题|一道题|题目).*") || userQuery.contains("来道题"))
                && (keyword.isEmpty() || keyword.length() <= 2 || "题".equals(keyword) || "算法题".equals(keyword));
        if (isRandom) {
            return list("");
        }
        if (keyword.isEmpty()) {
            keyword = userQuery.trim();
        }
        return findByTitle(keyword);
    }

    private static String stripQueryParams(String url) {
        if (url == null || !url.contains("?")) return url;
        return url.split("\\?")[0];
    }

    private AgentToolResult resultForQuestion(AlgorithmQuestion q, String message) {
        AgentToolResult out = AgentToolResult.ok("algorithm_question", message)
                .withTitle(q.getTitle())
                .putData("id", q.getId())
                .putData("title", q.getTitle())
                .putData("difficulty", q.getDifficulty())
                .putData("source", q.getSource())
                .putData("leetcodeProblemId", q.getLeetcodeProblemId());
        if (q.getDescription() != null && !q.getDescription().isBlank()) {
            out.withText(q.getDescription().length() > 400 ? q.getDescription().substring(0, 400) + "..." : q.getDescription());
        }
        String ideUrl = localIdeUrl(q.getId());
        if (ideUrl != null) {
            out.addLink(q.getTitle() != null ? q.getTitle() : "在线练习", ideUrl, "local_ide");
        } else {
            out.putData("linkHint", "请在配置中设置 app.base-url 后生成本站在线 IDE 链接。");
        }
        return out;
    }

    private AgentToolResult externalLinkResult(String title, String url, String message) {
        return AgentToolResult.ok("algorithm_question", message)
                .withTitle(title)
                .addLink(title != null && !title.isBlank() ? title : "原题链接", url, "external_problem");
    }

    private String localIdeUrl(Long questionId) {
        if (questionId == null || appBaseUrl == null || appBaseUrl.isBlank()) {
            return null;
        }
        return appBaseUrl.replaceAll("/$", "") + "/ide?questionId=" + questionId;
    }

    private String extractKeyword(String userQuery) {
        if (userQuery == null) return "";
        return userQuery
                .replaceAll("(?i)(给我|来一道|推荐一道|一道|的|算法题|查询|搜索|一下)", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String safe(String value) {
        return value != null ? value : "-";
    }
}
