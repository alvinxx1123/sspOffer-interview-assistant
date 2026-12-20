package com.interview.assistant.controller;

import com.interview.assistant.entity.UserResume;
import com.interview.assistant.repository.UserResumeRepository;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResumeControllerTest {

    @Test
    void settingDefaultShouldClearPreviousDefaultAndDeletingDefaultShouldPromoteAnother() {
        List<UserResume> store = new ArrayList<>();
        UserResume first = resume(1L, true);
        UserResume second = resume(2L, false);
        store.add(first);
        store.add(second);

        UserResumeRepository repository = (UserResumeRepository) Proxy.newProxyInstance(
                UserResumeRepository.class.getClassLoader(),
                new Class<?>[]{UserResumeRepository.class},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "toString" -> "UserResumeRepositoryStub";
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            default -> null;
                        };
                    }
                    return switch (method.getName()) {
                        case "findById" -> store.stream().filter(item -> item.getId().equals(args[0])).findFirst();
                        case "findAll" -> new ArrayList<>(store);
                        case "save" -> {
                            UserResume resume = (UserResume) args[0];
                            store.removeIf(item -> item.getId().equals(resume.getId()));
                            store.add(resume);
                            yield resume;
                        }
                        case "count" -> (long) store.size();
                        case "deleteById" -> {
                            store.removeIf(item -> item.getId().equals(args[0]));
                            yield null;
                        }
                        default -> null;
                    };
                });
        ResumeController controller = new ResumeController(repository, null);

        controller.setDefault(2L);
        assertFalse(first.isDefaultResume());
        assertTrue(second.isDefaultResume());

        controller.delete(2L);
        assertEquals(1, store.size());
        assertTrue(first.isDefaultResume(), "删除默认简历后应自动指定剩余简历为默认");
    }

    private UserResume resume(Long id, boolean defaultResume) {
        UserResume resume = new UserResume();
        resume.setId(id);
        resume.setName("简历" + id);
        resume.setDefaultResume(defaultResume);
        return resume;
    }
}
