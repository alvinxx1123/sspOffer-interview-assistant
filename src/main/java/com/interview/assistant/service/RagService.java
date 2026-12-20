package com.interview.assistant.service;

import com.interview.assistant.config.InterviewSegmentStore;
import com.interview.assistant.entity.InterviewExperience;
import com.interview.assistant.model.RagRetrievedSnippet;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingStore;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 面经 RAG：按字段分块（Field-based Chunk）索引，支持按 experienceId 限流与按类型聚合。
 */
@Service
public class RagService {

    private static final Logger log = LoggerFactory.getLogger(RagService.class);
    private static final int MAX_CHARS_PER_CHUNK = 800;
    private static final int CHUNK_OVERLAP = 120;
    private static final int MAX_CHUNKS_PER_EXPERIENCE = 2;
    private static final double MIN_RELEVANT_VECTOR_SCORE = 0.50;
    private static final String INDEX_VERSION = "2";
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[a-zA-Z0-9+#.]+|[\\p{IsHan}]+");
    private static final String TYPE_OVERVIEW = "总述";
    private static final String TYPE_INTERNSHIP = "实习";
    private static final String TYPE_PROJECT = "项目";
    private static final String TYPE_BAGU_JAVA = "八股_Java";
    private static final String TYPE_BAGU_AI = "八股_AI";
    private static final String TYPE_ALGORITHM = "算法";

    public enum RetrievalStrategy {
        BM25,
        VECTOR,
        HYBRID,
        RERANKER
    }

    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore;

    public RagService(EmbeddingModel embeddingModel, EmbeddingStore<TextSegment> embeddingStore) {
        this.embeddingModel = embeddingModel;
        this.embeddingStore = embeddingStore;
    }

    @PostConstruct
    public void init() {
        log.info("RAG Service initialized (field-based chunk)");
    }

    public void indexExperiences(List<InterviewExperience> experiences) {
        for (InterviewExperience exp : experiences) {
            indexExperience(exp);
        }
    }

    @Async
    public void indexExperiencesAsync(List<InterviewExperience> experiences) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                indexExperiences(experiences);
                log.info("RAG 异步索引完成: {} 条，尝试次数: {}", experiences.size(), attempt);
                return;
            } catch (Exception e) {
                if (attempt == 2) {
                    log.error("RAG 异步索引失败，已重试一次", e);
                } else {
                    log.warn("RAG 异步索引失败，准备重试: {}", e.getMessage());
                }
            }
        }
    }

    /** 全量重建前清空向量库（用于启动时 reindex） */
    public void clearAll() {
        if (embeddingStore instanceof InterviewSegmentStore store) {
            store.clear();
        }
    }

    public void removeExperience(Long experienceId) {
        if (experienceId != null && embeddingStore instanceof InterviewSegmentStore store) {
            store.removeByExperienceId(experienceId);
        }
    }

    public void indexExperience(InterviewExperience exp) {
        if (exp.getId() != null && embeddingStore instanceof InterviewSegmentStore store) {
            store.removeByExperienceId(exp.getId());
        }
        List<ChunkMeta> chunks = buildChunks(exp);
        for (ChunkMeta c : chunks) {
            if (c.text == null || c.text.isBlank()) continue;
            List<String> pieces = splitText(c.text);
            for (int i = 0; i < pieces.size(); i++) {
                String text = pieces.get(i);
                Map<String, String> metaMap = new HashMap<>();
                metaMap.put("experienceId", exp.getId() != null ? exp.getId().toString() : "");
                metaMap.put("company", exp.getCompany() != null ? exp.getCompany() : "");
                if (exp.getDepartment() != null) metaMap.put("department", exp.getDepartment());
                metaMap.put("position", exp.getPosition() != null ? exp.getPosition() : "");
                metaMap.put("source", exp.getSource() != null ? exp.getSource() : "");
                metaMap.put("type", c.type);
                metaMap.put("chunkIndex", String.valueOf(i));
                metaMap.put("indexVersion", INDEX_VERSION);
                metaMap.put("citationId", citationId(metaMap.get("experienceId"), c.type, text));
                TextSegment segment = TextSegment.from(text, Metadata.from(metaMap));
                Embedding embedding = embeddingModel.embed(text).content();
                embeddingStore.add(embedding, segment);
            }
        }
    }

    private List<String> splitText(String text) {
        if (text == null || text.length() <= MAX_CHARS_PER_CHUNK) {
            return text != null ? List.of(text) : List.of();
        }
        List<String> pieces = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(text.length(), start + MAX_CHARS_PER_CHUNK);
            pieces.add(text.substring(start, end));
            if (end == text.length()) break;
            start = Math.max(end - CHUNK_OVERLAP, start + 1);
        }
        return pieces;
    }

    /** BM25 + vector recall + deterministic reranker, returning traceable evidence. */
    public List<RagRetrievedSnippet> searchWithCitations(String query,
                                                         String company,
                                                         String department,
                                                         int maxResults) {
        return requireEvidence(retrieve(query, company, department, maxResults, RetrievalStrategy.RERANKER, true));
    }

    /**
     * 统一检索入口：线上搜索与离线评测都走这里，只改变策略和是否限制每篇面经的片段数。
     */
    public List<RagRetrievedSnippet> retrieve(String query,
                                              String company,
                                              String department,
                                              int maxResults,
                                              RetrievalStrategy strategy,
                                              boolean limitPerExperience) {
        if (query == null || query.isBlank() || maxResults <= 0) {
            return List.of();
        }
        RetrievalStrategy effectiveStrategy = strategy != null ? strategy : RetrievalStrategy.RERANKER;
        List<TextSegment> allSegments = allSegments();
        List<TextSegment> filteredSegments = filterSegments(allSegments, company, department);
        List<String> queryTokens = tokenize(query);
        Map<String, Candidate> candidates = new LinkedHashMap<>();

        if (effectiveStrategy != RetrievalStrategy.VECTOR) {
            addBm25Candidates(candidates, filteredSegments, queryTokens);
        }
        if (effectiveStrategy != RetrievalStrategy.BM25) {
            addVectorCandidates(candidates, query, company, department, allSegments.size(), maxResults);
        }
        normalizeCandidateScores(candidates.values());
        for (Candidate candidate : candidates.values()) {
            candidate.score = scoreCandidate(candidate, query, queryTokens, effectiveStrategy);
        }

        List<Candidate> ranked = candidates.values().stream()
                .filter(candidate -> candidate.score > 0.0)
                .filter(candidate -> !candidate.segment.text().matches("(?s).*\\n(?:实习经历|项目经历|八股|大模型八股|算法题): \\[\\s*\\]\\s*"))
                .sorted(Comparator.comparingDouble((Candidate candidate) -> candidate.score).reversed()
                        .thenComparing(candidate -> citationId(candidate.segment)))
                .toList();
        Map<String, Integer> experienceCounts = new LinkedHashMap<>();
        List<RagRetrievedSnippet> results = new ArrayList<>();
        for (Candidate candidate : ranked) {
            String experienceId = meta(candidate.segment, "experienceId");
            String experienceKey = experienceId.isBlank() ? citationId(candidate.segment) : experienceId;
            int count = experienceCounts.getOrDefault(experienceKey, 0);
            if (limitPerExperience && count >= MAX_CHUNKS_PER_EXPERIENCE) {
                continue;
            }
            experienceCounts.put(experienceKey, count + 1);
            RagRetrievedSnippet snippet = toRetrievedSnippet(candidate);
            snippet.setRank(results.size() + 1);
            results.add(snippet);
            if (results.size() >= maxResults) {
                break;
            }
        }
        return results;
    }

    private double scoreCandidate(Candidate candidate, String query,
                                  List<String> queryTokens, RetrievalStrategy strategy) {
        return switch (strategy) {
            case BM25 -> candidate.normalizedBm25Score;
            case VECTOR -> candidate.normalizedVectorScore;
            case HYBRID -> candidate.normalizedVectorScore * 0.55 + candidate.normalizedBm25Score * 0.45;
            case RERANKER -> rerankScore(candidate, query, queryTokens);
        };
    }

    /** Compatibility adapter for existing prompt callers; citations remain visible in the text. */
    public List<String> search(String query, String company, String department, int maxResults) {
        return searchWithCitations(query, company, department, maxResults).stream()
                .map(snippet -> formatCitation(snippet, 800))
                .toList();
    }

    public List<String> search(String query, int maxResults) {
        return search(query, null, null, maxResults);
    }

    /**
     * 结构化检索：按类型分组，用于深挖问题生成时拼【参考面经-实习】等。
     * 同一 experienceId 最多 2 块，再按 type 聚合为 Map<type, List<text>>。
     */
    public Map<String, String> searchStructuredForDeepQuestions(String query, String company, String department) {
        Map<String, List<String>> byType = new LinkedHashMap<>();
        List<RagRetrievedSnippet> retrieved = requireEvidence(
                retrieve(query, company, department, 25, RetrievalStrategy.RERANKER, false));
        for (RagRetrievedSnippet snippet : retrieved) {
            String type = snippet.getType() != null && !snippet.getType().isBlank() ? snippet.getType() : TYPE_OVERVIEW;
            List<String> bucket = byType.computeIfAbsent(type, ignored -> new ArrayList<>());
            if (bucket.size() < 4) bucket.add(formatCitation(snippet, 600));
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (String type : List.of(TYPE_INTERNSHIP, TYPE_PROJECT, TYPE_BAGU_JAVA, TYPE_BAGU_AI, TYPE_ALGORITHM, TYPE_OVERVIEW)) {
            List<String> texts = byType.get(type);
            if (texts != null && !texts.isEmpty()) {
                out.put(type, String.join("\n\n---\n\n", texts));
            }
        }
        return out;
    }

    /** 无关问题不返回弱相关片段，避免把低分检索结果展示成有依据。 */
    private List<RagRetrievedSnippet> requireEvidence(List<RagRetrievedSnippet> snippets) {
        if (snippets == null || snippets.isEmpty()) return List.of();
        boolean relevant = snippets.stream().anyMatch(snippet ->
                snippet.getBm25Score() > 0.0 || snippet.getVectorScore() >= MIN_RELEVANT_VECTOR_SCORE);
        return relevant ? snippets : List.of();
    }

    private static boolean hasContent(String value) {
        return value != null && !value.isBlank() && !value.trim().matches("\\[\\s*\\]");
    }

    private List<ChunkMeta> buildChunks(InterviewExperience exp) {
        List<ChunkMeta> list = new ArrayList<>();
        String company = exp.getCompany() != null ? exp.getCompany() : "";
        String dept = exp.getDepartment() != null ? exp.getDepartment() : "";
        String pos = exp.getPosition() != null ? exp.getPosition() : "";

        String overview = "公司: " + company + "\n部门: " + dept + "\n岗位: " + pos + "\n内容: " + (exp.getContent() != null ? exp.getContent() : "");
        if (hasContent(exp.getContent()) && !"面经".equals(exp.getContent().trim())) list.add(new ChunkMeta(overview, TYPE_OVERVIEW));

        if (hasContent(exp.getInternshipExperiences()))
            list.add(new ChunkMeta("公司: " + company + "\n部门: " + dept + "\n实习经历: " + exp.getInternshipExperiences(), TYPE_INTERNSHIP));
        if (hasContent(exp.getProjectExperiences()))
            list.add(new ChunkMeta("公司: " + company + "\n部门: " + dept + "\n项目经历: " + exp.getProjectExperiences(), TYPE_PROJECT));
        else if (hasContent(exp.getProjectExperience()))
            list.add(new ChunkMeta("公司: " + company + "\n部门: " + dept + "\n项目经历: " + exp.getProjectExperience(), TYPE_PROJECT));
        if (hasContent(exp.getBaguQuestions()))
            list.add(new ChunkMeta("公司: " + company + "\n部门: " + dept + "\n八股: " + exp.getBaguQuestions(), TYPE_BAGU_JAVA));
        if (hasContent(exp.getLlmQuestions()))
            list.add(new ChunkMeta("公司: " + company + "\n部门: " + dept + "\n大模型八股: " + exp.getLlmQuestions(), TYPE_BAGU_AI));
        if (hasContent(exp.getAlgorithmQuestions())) {
            String algo = "公司: " + company + "\n部门: " + dept + "\n算法题: " + exp.getAlgorithmQuestions();
            if (exp.getAlgorithmLink() != null && !exp.getAlgorithmLink().isBlank()) algo += "\n算法原题链接: " + exp.getAlgorithmLink();
            list.add(new ChunkMeta(algo, TYPE_ALGORITHM));
        }
        return list;
    }

    public long indexSize() {
        if (embeddingStore instanceof InterviewSegmentStore store) {
            return store.segmentCount();
        }
        return 0;
    }



    private void addBm25Candidates(Map<String, Candidate> candidates,
                                   List<TextSegment> segments,
                                   List<String> queryTokens) {
        if (segments.isEmpty() || queryTokens.isEmpty()) {
            return;
        }
        Map<TextSegment, List<String>> documentTokens = new LinkedHashMap<>();
        Map<String, Integer> documentFrequency = new HashMap<>();
        int totalTerms = 0;
        for (TextSegment segment : segments) {
            List<String> tokens = tokenize(searchableText(segment));
            documentTokens.put(segment, tokens);
            totalTerms += tokens.size();
            for (String token : new LinkedHashSet<>(tokens)) {
                documentFrequency.merge(token, 1, Integer::sum);
            }
        }
        double averageLength = (double) totalTerms / (double) segments.size();
        for (TextSegment segment : segments) {
            double score = bm25Score(
                    queryTokens,
                    documentTokens.get(segment),
                    documentFrequency,
                    segments.size(),
                    averageLength
            );
            if (score > 0.0) {
                candidates.computeIfAbsent(segmentKey(segment), ignored -> new Candidate(segment)).bm25Score = score;
            }
        }
    }

    private void addVectorCandidates(Map<String, Candidate> candidates,
                                     String query,
                                     String company,
                                     String department,
                                     int segmentCount,
                                     int maxResults) {
        Embedding queryEmbedding = embeddingModel.embed(query).content();
        int fetch = segmentCount > 0 ? segmentCount : Math.max(50, maxResults * 8);
        for (EmbeddingMatch<TextSegment> match : embeddingStore.findRelevant(queryEmbedding, fetch, 0.0)) {
            TextSegment segment = match.embedded();
            if (segment == null || !matchesFilter(segment, company, department)) {
                continue;
            }
            Candidate candidate = candidates.computeIfAbsent(segmentKey(segment), ignored -> new Candidate(segment));
            candidate.vectorScore = Math.max(candidate.vectorScore, match.score());
        }
    }

    private double bm25Score(List<String> queryTokens,
                             List<String> documentTokens,
                             Map<String, Integer> documentFrequency,
                             int documentCount,
                             double averageLength) {
        if (documentTokens == null || documentTokens.isEmpty() || averageLength <= 0.0) {
            return 0.0;
        }
        Map<String, Integer> termFrequency = new HashMap<>();
        for (String token : documentTokens) {
            termFrequency.merge(token, 1, Integer::sum);
        }
        double score = 0.0;
        for (String token : new LinkedHashSet<>(queryTokens)) {
            int frequency = termFrequency.getOrDefault(token, 0);
            if (frequency == 0) {
                continue;
            }
            int frequencyInDocuments = documentFrequency.getOrDefault(token, 0);
            double idf = Math.log(1.0 + (documentCount - frequencyInDocuments + 0.5) / (frequencyInDocuments + 0.5));
            double denominator = frequency + 1.2 * (0.25 + 0.75 * documentTokens.size() / averageLength);
            score += idf * (frequency * 2.2) / denominator;
        }
        return score;
    }

    private void normalizeCandidateScores(Collection<Candidate> candidates) {
        double maxBm25 = candidates.stream().mapToDouble(candidate -> candidate.bm25Score).max().orElse(0.0);
        double maxVector = candidates.stream().mapToDouble(candidate -> candidate.vectorScore).max().orElse(0.0);
        for (Candidate candidate : candidates) {
            candidate.normalizedBm25Score = maxBm25 > 0.0 ? candidate.bm25Score / maxBm25 : 0.0;
            candidate.normalizedVectorScore = maxVector > 0.0 ? candidate.vectorScore / maxVector : 0.0;
        }
    }

    private double rerankScore(Candidate candidate, String query, List<String> queryTokens) {
        double hybrid = candidate.normalizedVectorScore * 0.45 + candidate.normalizedBm25Score * 0.35;
        return hybrid
                + tokenCoverage(queryTokens, candidate.segment) * 0.15
                + phraseBonus(query, candidate.segment) * 0.03
                + typeIntentBonus(query, candidate.segment) * 0.02;
    }

    private double tokenCoverage(List<String> queryTokens, TextSegment segment) {
        if (queryTokens.isEmpty()) {
            return 0.0;
        }
        Set<String> uniqueTokens = new LinkedHashSet<>(queryTokens);
        String text = normalize(searchableText(segment));
        long hits = uniqueTokens.stream().filter(token -> text.contains(normalize(token))).count();
        return (double) hits / (double) uniqueTokens.size();
    }

    private double phraseBonus(String query, TextSegment segment) {
        String normalizedQuery = normalize(query);
        return normalizedQuery.length() >= 4 && normalize(searchableText(segment)).contains(normalizedQuery) ? 1.0 : 0.0;
    }

    private double typeIntentBonus(String query, TextSegment segment) {
        String normalizedQuery = normalize(query);
        String type = normalize(meta(segment, "type"));
        if ((normalizedQuery.contains("算法") || normalizedQuery.contains("题")) && type.contains("算法")) return 1.0;
        if ((normalizedQuery.contains("项目") || normalizedQuery.contains("系统")) && type.contains("项目")) return 1.0;
        if ((normalizedQuery.contains("实习") || normalizedQuery.contains("经历")) && type.contains("实习")) return 1.0;
        if ((normalizedQuery.contains("八股") || normalizedQuery.contains("原理")) && type.contains("八股")) return 1.0;
        return 0.0;
    }

    private List<TextSegment> allSegments() {
        return embeddingStore instanceof InterviewSegmentStore store ? store.allSegments() : List.of();
    }

    private List<TextSegment> filterSegments(List<TextSegment> segments, String company, String department) {
        return segments.stream().filter(segment -> matchesFilter(segment, company, department)).toList();
    }

    private boolean matchesFilter(TextSegment segment, String company, String department) {
        if (segment == null) {
            return false;
        }
        if (company != null && !company.isBlank() && !company.equals(meta(segment, "company"))) {
            return false;
        }
        return department == null || department.isBlank() || department.equals(meta(segment, "department"));
    }

    private List<String> tokenize(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        Matcher matcher = TOKEN_PATTERN.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String token = matcher.group();
            if (isCjk(token)) {
                addCjkTokens(tokens, token);
            } else if (token.length() >= 2) {
                tokens.add(token);
            }
        }
        return tokens.stream().filter(token -> !isStopToken(token)).toList();
    }

    private void addCjkTokens(List<String> tokens, String token) {
        if (token.length() <= 2) {
            tokens.add(token);
            return;
        }
        tokens.add(token);
        for (int i = 0; i < token.length() - 1; i++) {
            tokens.add(token.substring(i, i + 2));
        }
    }

    private boolean isCjk(String token) {
        return token.codePoints().anyMatch(codePoint -> Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN);
    }

    private boolean isStopToken(String token) {
        return Set.of("公司", "部门", "岗位", "面经", "面试", "怎么", "原题").contains(token);
    }

    private String searchableText(TextSegment segment) {
        return String.join(" ",
                meta(segment, "company"),
                meta(segment, "department"),
                meta(segment, "position"),
                meta(segment, "type"),
                segment != null && segment.text() != null ? segment.text() : "");
    }

    private String segmentKey(TextSegment segment) {
        return meta(segment, "experienceId") + "|" + meta(segment, "type") + "|" + normalize(segment.text());
    }

    static String citationId(TextSegment segment) {
        String stored = meta(segment, "citationId");
        return stored.isBlank()
                ? citationId(meta(segment, "experienceId"), meta(segment, "type"), segment != null ? segment.text() : "")
                : stored;
    }

    private static String citationId(String experienceId, String type, String text) {
        String seed = String.join("|", safe(experienceId), safe(type), safe(text));
        String uuid = UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8)).toString();
        return "rag-" + uuid.substring(0, 12);
    }

    public static String formatCitation(RagRetrievedSnippet snippet, int maxTextLength) {
        String text = safe(snippet.getText());
        if (maxTextLength > 0 && text.length() > maxTextLength) {
            text = text.substring(0, maxTextLength) + "...";
        }
        List<String> source = new ArrayList<>();
        if (snippet.getSource() != null && !snippet.getSource().isBlank()) source.add(snippet.getSource());
        if (snippet.getCompany() != null && !snippet.getCompany().isBlank()) source.add(snippet.getCompany());
        if (snippet.getDepartment() != null && !snippet.getDepartment().isBlank()) source.add(snippet.getDepartment());
        if (snippet.getType() != null && !snippet.getType().isBlank()) source.add(snippet.getType());
        String metadata = source.isEmpty() ? "" : " " + String.join(" / ", source);
        return "[" + safe(snippet.getCitationId()) + "]" + metadata + "\n" + text;
    }

    private RagRetrievedSnippet toRetrievedSnippet(Candidate candidate) {
        RagRetrievedSnippet snippet = new RagRetrievedSnippet();
        snippet.setText(candidate.segment.text());
        snippet.setScore(round(candidate.score));
        snippet.setVectorScore(round(candidate.vectorScore));
        snippet.setBm25Score(round(candidate.bm25Score));
        snippet.setRerankScore(round(candidate.score));
        snippet.setCitationId(citationId(candidate.segment));
        snippet.setExperienceId(meta(candidate.segment, "experienceId"));
        snippet.setCompany(meta(candidate.segment, "company"));
        snippet.setDepartment(meta(candidate.segment, "department"));
        snippet.setPosition(meta(candidate.segment, "position"));
        snippet.setSource(meta(candidate.segment, "source"));
        snippet.setType(meta(candidate.segment, "type"));
        snippet.setIndexVersion(meta(candidate.segment, "indexVersion"));
        return snippet;
    }

    private static String meta(TextSegment segment, String key) {
        if (segment == null || segment.metadata() == null || segment.metadata().get(key) == null) {
            return "";
        }
        return segment.metadata().get(key).toString();
    }

    private String normalize(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private double round(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }

    private static String safe(String value) {
        return value != null ? value : "";
    }

    private static class Candidate {
        private final TextSegment segment;
        private double score;
        private double vectorScore;
        private double bm25Score;
        private double normalizedVectorScore;
        private double normalizedBm25Score;

        private Candidate(TextSegment segment) {
            this.segment = segment;
        }
    }

    private static class ChunkMeta {
        final String text;
        final String type;

        ChunkMeta(String text, String type) {
            this.text = text;
            this.type = type;
        }
    }
}
