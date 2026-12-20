package com.interview.assistant.service;

import com.interview.assistant.entity.InterviewTurn;
import com.interview.assistant.entity.LearningProgress;
import com.interview.assistant.model.InterviewTurnAssessment;
import com.interview.assistant.repository.LearningProgressRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 从逐题记录中提取主题，维护跨场次的学习进度。 */
@Service
public class LearningProgressService {

    private static final Pattern TECH_TOKEN = Pattern.compile(
            "(?i)(redis|mysql|kafka|jvm|spring|hashmap|concurrenthashmap|tcp|http|rag|langchain|transformer|prompt|"
                    + "java|golang|python|docker|kubernetes|react|vue|node|mongodb|postgresql|elasticsearch|rocketmq|"
                    + "zookeeper|netty|grpc|linux)");
    private static final List<String> CN_TOPICS = List.of(
            "缓存一致性", "分布式事务", "消息队列", "线程池", "索引", "事务", "并发", "网络", "操作系统",
            "动态规划", "链表", "二叉树", "微调", "项目", "实习", "算法"
    );

    private final LearningProgressRepository repository;

    public LearningProgressService(LearningProgressRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void recordTurn(InterviewTurn turn, InterviewTurnAssessment assessment) {
        if (turn == null || turn.getQuestion() == null || turn.getQuestion().isBlank()) return;
        List<String> topics = extractTopics(turn.getQuestion(), assessment);
        String signal = assessment != null ? assessment.getOverallSignal() : null;
        LocalDateTime now = LocalDateTime.now();
        for (String topic : topics) {
            String key = topic.toLowerCase(Locale.ROOT);
            LearningProgress progress = repository.findByTopicKey(key).orElseGet(LearningProgress::new);
            progress.setTopic(topic);
            progress.setTopicKey(key);
            progress.setCategory(categoryOf(turn.getQuestion()));
            progress.setAttempts(progress.getAttempts() + 1);
            progress.setLastPracticedAt(now);
            progress.setLastQuestion(turn.getQuestion());
            progress.setEvidenceTurnId(turn.getId());
            progress.setUpdatedAt(now);
            if (turn.isHintUsed()) progress.setHintCount(progress.getHintCount() + 1);
            if ("strong".equals(signal)) progress.setStrongCount(progress.getStrongCount() + 1);
            else if ("medium".equals(signal)) progress.setMediumCount(progress.getMediumCount() + 1);
            else if ("weak".equals(signal)) progress.setWeakCount(progress.getWeakCount() + 1);
            progress.setLastSignal(signal);
            progress.setNextReviewAt(now.plusDays("strong".equals(signal) ? 7 : "medium".equals(signal) ? 3 : 1));
            repository.save(progress);
        }
    }

    public List<LearningProgress> list() {
        return repository.findAll().stream()
                .sorted(Comparator
                        .comparingInt((LearningProgress item) -> weaknessScore(item)).reversed()
                        .thenComparing(LearningProgress::getLastPracticedAt,
                                Comparator.nullsLast(Comparator.reverseOrder())))
                .collect(Collectors.toList());
    }

    @Transactional
    public void delete(Long id) {
        repository.deleteById(id);
    }

    public String formatWeakTopics(int limit) {
        return list().stream()
                .filter(item -> item.getWeakCount() > 0 || item.getMediumCount() > 0)
                .limit(limit)
                .map(item -> item.getTopic() + "（薄弱 " + item.getWeakCount() + " 次，提示 "
                        + item.getHintCount() + " 次）")
                .collect(Collectors.joining("；"));
    }

    private int weaknessScore(LearningProgress item) {
        return item.getWeakCount() * 3 + item.getMediumCount() * 2 - item.getStrongCount();
    }

    private List<String> extractTopics(String question, InterviewTurnAssessment assessment) {
        Map<String, String> topics = new LinkedHashMap<>();
        Matcher matcher = TECH_TOKEN.matcher(question);
        while (matcher.find()) {
            String token = matcher.group(1);
            topics.putIfAbsent(token.toLowerCase(Locale.ROOT), canonicalTech(token));
        }
        for (String topic : CN_TOPICS) {
            if (question.contains(topic)) topics.putIfAbsent(topic.toLowerCase(Locale.ROOT), topic);
        }
        if (assessment != null) {
            for (String missing : assessment.getMissingPoints()) {
                if (missing == null || missing.isBlank()) continue;
                String shortTopic = missing.trim();
                if (shortTopic.length() > 40) shortTopic = shortTopic.substring(0, 40);
                topics.putIfAbsent(shortTopic.toLowerCase(Locale.ROOT), shortTopic);
                if (topics.size() >= 6) break;
            }
        }
        if (topics.isEmpty()) topics.put("general", "综合");
        return new ArrayList<>(topics.values()).stream().limit(6).toList();
    }

    private String canonicalTech(String token) {
        return switch (token.toLowerCase(Locale.ROOT)) {
            case "redis" -> "Redis";
            case "mysql" -> "MySQL";
            case "kafka" -> "Kafka";
            case "jvm" -> "JVM";
            case "spring" -> "Spring";
            case "hashmap" -> "HashMap";
            case "concurrenthashmap" -> "ConcurrentHashMap";
            case "tcp" -> "TCP";
            case "http" -> "HTTP";
            case "rag" -> "RAG";
            case "langchain" -> "LangChain";
            case "transformer" -> "Transformer";
            case "prompt" -> "Prompt";
            case "java" -> "Java";
            case "golang" -> "Go";
            case "python" -> "Python";
            case "docker" -> "Docker";
            case "kubernetes" -> "Kubernetes";
            case "react" -> "React";
            case "vue" -> "Vue";
            case "node" -> "Node.js";
            case "mongodb" -> "MongoDB";
            case "postgresql" -> "PostgreSQL";
            case "elasticsearch" -> "Elasticsearch";
            case "rocketmq" -> "RocketMQ";
            case "zookeeper" -> "ZooKeeper";
            case "netty" -> "Netty";
            case "grpc" -> "gRPC";
            case "linux" -> "Linux";
            default -> token;
        };
    }

    private String categoryOf(String question) {
        if (question.contains("算法") || question.contains("手撕") || question.contains("链表")) return "算法";
        if (question.contains("项目") || question.contains("架构") || question.contains("系统设计")) return "项目";
        if (question.contains("实习") || question.contains("经历")) return "实习";
        if (question.contains("Transformer") || question.contains("RAG") || question.contains("大模型")) return "大模型";
        return "八股";
    }
}
