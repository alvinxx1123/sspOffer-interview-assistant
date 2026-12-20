package com.interview.assistant.service;

import com.interview.assistant.entity.InterviewTurn;
import com.interview.assistant.entity.LearningProgress;
import com.interview.assistant.model.InterviewTurnAssessment;
import com.interview.assistant.repository.LearningProgressRepository;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LearningProgressServiceTest {

    @Test
    void shouldAggregateAttemptsSignalsAndHintsByTopic() {
        List<LearningProgress> store = new ArrayList<>();
        LearningProgressRepository repository = (LearningProgressRepository) Proxy.newProxyInstance(
                LearningProgressRepository.class.getClassLoader(),
                new Class<?>[]{LearningProgressRepository.class},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "toString" -> "LearningProgressRepositoryStub";
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            default -> null;
                        };
                    }
                    return switch (method.getName()) {
                        case "findByTopicKey" -> store.stream()
                                .filter(item -> item.getTopicKey().equals(args[0])).findFirst();
                        case "findAll" -> new ArrayList<>(store);
                        case "save" -> {
                            LearningProgress item = (LearningProgress) args[0];
                            if (item.getId() == null) item.setId((long) store.size() + 1);
                            store.removeIf(existing -> existing.getId().equals(item.getId()));
                            store.add(item);
                            yield item;
                        }
                        case "deleteById" -> {
                            store.removeIf(item -> item.getId().equals(args[0]));
                            yield null;
                        }
                        default -> null;
                    };
                });
        LearningProgressService service = new LearningProgressService(repository);

        InterviewTurn weakTurn = new InterviewTurn();
        weakTurn.setId(1L);
        weakTurn.setQuestion("Redis 如何保证缓存一致性？");
        weakTurn.setHintUsed(true);
        InterviewTurnAssessment weak = new InterviewTurnAssessment();
        weak.setOverallSignal("weak");
        service.recordTurn(weakTurn, weak);

        InterviewTurn strongTurn = new InterviewTurn();
        strongTurn.setId(2L);
        strongTurn.setQuestion("Redis 缓存击穿怎么处理？");
        InterviewTurnAssessment strong = new InterviewTurnAssessment();
        strong.setOverallSignal("strong");
        service.recordTurn(strongTurn, strong);

        LearningProgress redis = store.stream().filter(item -> "Redis".equals(item.getTopic())).findFirst().orElseThrow();
        assertEquals(2, redis.getAttempts());
        assertEquals(1, redis.getWeakCount());
        assertEquals(1, redis.getStrongCount());
        assertEquals(1, redis.getHintCount());
        assertTrue(service.formatWeakTopics(5).contains("Redis"));
        assertFalse(service.list().isEmpty());

        service.delete(redis.getId());
        assertTrue(store.stream().noneMatch(item -> "Redis".equals(item.getTopic())));
    }
}
