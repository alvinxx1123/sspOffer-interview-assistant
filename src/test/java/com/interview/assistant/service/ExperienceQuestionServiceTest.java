package com.interview.assistant.service;

import com.interview.assistant.entity.ExperienceQuestion;
import com.interview.assistant.entity.InterviewExperience;
import com.interview.assistant.repository.ExperienceQuestionRepository;
import com.interview.assistant.repository.InterviewExperienceRepository;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExperienceQuestionServiceTest {

    @Test
    void structuredFieldsShouldBecomePracticeQuestionsWithAnswersAndLinks() {
        Map<Long, InterviewExperience> experiences = new LinkedHashMap<>();
        InterviewExperience exp = new InterviewExperience();
        exp.setId(1L);
        exp.setCompany("字节跳动");
        exp.setDepartment("基础架构");
        exp.setBaguQuestions("[\"HashMap 原理\",\"线程池参数\"]");
        exp.setBaguAnswers("[\"数组加链表\",\"核心线程数\"]");
        exp.setLlmQuestions("RAG 原理\n微调方法");
        exp.setAlgorithmQuestions("[\"LRU 缓存\"]");
        exp.setAlgorithmLink("https://leetcode.cn/problems/lru-cache");
        exp.setInternshipExperiences("[]");
        experiences.put(1L, exp);

        List<ExperienceQuestion> store = new ArrayList<>();
        ExperienceQuestionRepository questionRepository = proxy(ExperienceQuestionRepository.class,
                (p, method, args) -> switch (method.getName()) {
                    case "deleteByExperienceId" -> {
                        store.removeIf(item -> item.getExperienceId().equals(args[0]));
                        yield null;
                    }
                    case "flush" -> null;
                    case "saveAll" -> {
                        for (Object item : (Iterable<?>) args[0]) {
                            ExperienceQuestion question = (ExperienceQuestion) item;
                            question.setId((long) store.size() + 1);
                            store.add(question);
                        }
                        yield args[0];
                    }
                    case "findByExperienceIdOrderByOrderIndexAscIdAsc" -> store.stream()
                            .filter(item -> item.getExperienceId().equals(args[0]))
                            .toList();
                    default -> defaultValue(method.getReturnType());
                });
        InterviewExperienceRepository experienceRepository = proxy(InterviewExperienceRepository.class,
                (p, method, args) -> switch (method.getName()) {
                    case "findById" -> Optional.ofNullable(experiences.get(args[0]));
                    default -> defaultValue(method.getReturnType());
                });

        ExperienceQuestionService service = new ExperienceQuestionService(questionRepository, experienceRepository);
        service.syncForExperience(exp);

        List<ExperienceQuestion> questions = service.list(1L);
        assertEquals(5, questions.size());
        assertEquals("HashMap 原理", questions.get(0).getQuestion());
        assertEquals("数组加链表", questions.get(0).getAnswer());
        assertEquals("大模型", questions.get(2).getCategory());
        assertEquals("LRU 缓存", questions.get(4).getQuestion());
        assertEquals("https://leetcode.cn/problems/lru-cache", questions.get(4).getLink());

        Map<String, Object> payload = service.buildPracticePayload(1L);
        assertEquals("字节跳动", payload.get("company"));
        assertTrue(String.valueOf(payload.get("questionText")).contains("1. [八股] HashMap 原理"));
        assertTrue(String.valueOf(payload.get("questionText")).contains("5. [算法] LRU 缓存"));
    }

    @Test
    void rawContentShouldFallbackToQuestionLikeLines() {
        Map<Long, InterviewExperience> experiences = new LinkedHashMap<>();
        InterviewExperience exp = new InterviewExperience();
        exp.setId(2L);
        exp.setCompany("美团");
        exp.setContent("1. Redis 如何保证缓存一致性？\n2. 讲一下项目难点\n3. 一些普通描述");
        experiences.put(2L, exp);

        List<ExperienceQuestion> store = new ArrayList<>();
        ExperienceQuestionRepository questionRepository = proxy(ExperienceQuestionRepository.class,
                (p, method, args) -> switch (method.getName()) {
                    case "deleteByExperienceId" -> {
                        store.removeIf(item -> item.getExperienceId().equals(args[0]));
                        yield null;
                    }
                    case "flush" -> null;
                    case "saveAll" -> {
                        for (Object item : (Iterable<?>) args[0]) {
                            ExperienceQuestion question = (ExperienceQuestion) item;
                            question.setId((long) store.size() + 1);
                            store.add(question);
                        }
                        yield args[0];
                    }
                    case "findByExperienceIdOrderByOrderIndexAscIdAsc" -> store.stream()
                            .filter(item -> item.getExperienceId().equals(args[0]))
                            .toList();
                    default -> defaultValue(method.getReturnType());
                });
        InterviewExperienceRepository experienceRepository = proxy(InterviewExperienceRepository.class,
                (p, method, args) -> switch (method.getName()) {
                    case "findById" -> Optional.ofNullable(experiences.get(args[0]));
                    default -> defaultValue(method.getReturnType());
                });

        ExperienceQuestionService service = new ExperienceQuestionService(questionRepository, experienceRepository);
        service.syncForExperience(exp);

        List<ExperienceQuestion> questions = service.list(2L);
        assertEquals(2, questions.size());
        assertEquals("Redis 如何保证缓存一致性？", questions.get(0).getQuestion());
        assertEquals("其他", questions.get(0).getCategory());
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == long.class) return 0L;
        if (type == int.class) return 0;
        if (type.isPrimitive()) return 0;
        return null;
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, RepositoryHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "toString" -> proxy.getClass().getSimpleName();
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            default -> null;
                        };
                    }
                    return handler.handle(proxy, method, args);
                });
    }

    private interface RepositoryHandler {
        Object handle(Object proxy, java.lang.reflect.Method method, Object[] args);
    }
}
