package com.interview.assistant.controller;

import com.interview.assistant.entity.ApplicationRecord;
import com.interview.assistant.repository.ApplicationRecordRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ApplicationControllerTest {

    @Test
    void createShouldPersistDepartmentPositionAndResumeLink() {
        Map<Long, ApplicationRecord> store = new LinkedHashMap<>();
        ApplicationRecordRepository repository = (ApplicationRecordRepository) Proxy.newProxyInstance(
                ApplicationRecordRepository.class.getClassLoader(),
                new Class<?>[]{ApplicationRecordRepository.class},
                (proxy, method, args) -> {
                    if ("save".equals(method.getName())) {
                        ApplicationRecord record = (ApplicationRecord) args[0];
                        if (record.getId() == null) record.setId((long) store.size() + 1);
                        store.put(record.getId(), record);
                        return record;
                    }
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "toString" -> "ApplicationRecordRepositoryStub";
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            default -> null;
                        };
                    }
                    return null;
                });
        ApplicationController controller = new ApplicationController(repository);

        Map<String, Object> body = Map.of(
                "company", "腾讯",
                "status", "一面",
                "appliedAt", "2026-12-01",
                "department", "WXG",
                "position", "后端开发",
                "resumeId", "7"
        );
        ResponseEntity<?> response = controller.create(body);
        ApplicationRecord saved = store.values().iterator().next();

        assertEquals(200, response.getStatusCode().value());
        assertEquals("WXG", saved.getDepartment());
        assertEquals("后端开发", saved.getPosition());
        assertNotNull(saved.getResumeId());
        assertEquals(7L, saved.getResumeId());
    }
}
