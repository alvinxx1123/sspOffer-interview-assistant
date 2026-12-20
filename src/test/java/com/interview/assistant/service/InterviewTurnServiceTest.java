package com.interview.assistant.service;

import com.interview.assistant.entity.InterviewTurn;
import com.interview.assistant.model.InterviewTurnAssessment;
import com.interview.assistant.repository.InterviewTurnRepository;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InterviewTurnServiceTest {

    @Test
    void shouldPersistTurnsAndBuildTranscript() {
        List<InterviewTurn> store = new ArrayList<>();
        InterviewTurnRepository repository = (InterviewTurnRepository) Proxy.newProxyInstance(
                InterviewTurnRepository.class.getClassLoader(),
                new Class<?>[]{InterviewTurnRepository.class},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "toString" -> "InterviewTurnRepositoryStub";
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            default -> null;
                        };
                    }
                    return switch (method.getName()) {
                        case "findFirstBySessionIdAndTurnId" -> store.stream()
                                .filter(item -> item.getSessionId().equals(args[0]) && item.getTurnId().equals(args[1]))
                                .findFirst();
                        case "save" -> {
                            InterviewTurn turn = (InterviewTurn) args[0];
                            if (turn.getId() == null) {
                                turn.setId((long) store.size() + 1);
                                store.add(turn);
                            } else {
                                for (int i = 0; i < store.size(); i++) {
                                    if (store.get(i).getId().equals(turn.getId())) store.set(i, turn);
                                }
                            }
                            yield turn;
                        }
                        case "findBySessionIdOrderByCreatedAtAscIdAsc" -> store.stream()
                                .filter(item -> item.getSessionId().equals(args[0]))
                                .toList();
                        case "deleteBySessionId" -> {
                            store.removeIf(item -> item.getSessionId().equals(args[0]));
                            yield null;
                        }
                        default -> null;
                    };
                });
        InterviewTurnService service = new InterviewTurnService(repository, null);
        InterviewTurnAssessment assessment = new InterviewTurnAssessment();
        assessment.setOverallSignal("strong");

        service.record("s1", "turn-1", 1, "第一题", "我的回答", "继续追问", assessment, false);
        service.record("s1", "turn-2", 2, "第二题", "另一回答", "结束", null, false);

        List<InterviewTurn> turns = service.list("s1");
        assertEquals(2, turns.size());
        assertTrue(turns.get(0).getAssessmentJson().contains("strong"));
        String transcript = service.buildTranscript(turns);
        assertTrue(transcript.contains("第一题"));
        assertTrue(transcript.contains("我的回答"));
        assertTrue(transcript.contains("第二题"));

        service.deleteBySession("s1");
        assertTrue(service.list("s1").isEmpty());
    }
}
