package com.interview.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.repository.McpApprovalRequestRepository;
import com.interview.assistant.service.McpAccessException;
import com.interview.assistant.service.McpApprovalService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:journey;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "llm.api-key=",
        "zhipu.apiKey=",
        "app.mcp.api-token=secret",
        "app.mcp.approval-token=approve"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class UserJourneyHarnessTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private McpApprovalService approvalService;

    @Autowired
    private McpApprovalRequestRepository approvalRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void noKeyUserJourneyFromImportToSnapshotAndMcpApproval() throws Exception {
        String experienceBody = """
                [{"source":"牛客","company":"旅程公司","department":"后端","position":"后端开发","type":"校招",
                  "content":"一面问了缓存和索引","baguQuestions":"[\\"Redis 如何保证缓存一致性？\\"]",
                  "baguAnswers":"[\\"延迟双删\\"]","algorithmQuestions":"[\\"反转链表\\"]"}]
                """;
        MvcResult experienceResult = mockMvc.perform(post("/api/interviews/experiences")
                        .contentType(MediaType.APPLICATION_JSON).content(experienceBody))
                .andExpect(status().isOk()).andReturn();
        JsonNode experience = objectMapper.readTree(experienceResult.getResponse().getContentAsByteArray()).get(0);
        long experienceId = experience.path("id").asLong();

        JsonNode practice = json(mockMvc.perform(get("/api/interviews/experiences/{id}/practice", experienceId))
                .andExpect(status().isOk()).andReturn());
        assertTrue(practice.path("questionText").asText().contains("Redis 如何保证缓存一致性"));
        assertTrue(practice.path("questionText").asText().contains("反转链表"));
        long questionId = practice.path("questions").get(0).path("id").asLong();
        long otherQuestionId = practice.path("questions").get(1).path("id").asLong();

        JsonNode application = json(mockMvc.perform(post("/api/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"company":"旅程公司","status":"一面","appliedAt":"2026-12-01",
                                 "department":"后端","position":"后端开发","resumeId":7}
                                """))
                .andExpect(status().isOk()).andReturn());
        assertEquals("后端开发", application.path("position").asText());
        assertEquals(7L, application.path("resumeId").asLong());

        String sessionBody = """
                {"sessionId":"journey-session","questions":"1. 错误题目",
                 "resume":"后端简历","resumeId":"7","company":"旅程公司","department":"后端",
                 "position":"后端开发","stage":"一面","mode":"FOCUS",
                 "experienceId":"%d","questionId":"%d"}
                """.formatted(experienceId, questionId);
        JsonNode snapshot = json(mockMvc.perform(post("/api/interviews/sessions")
                        .contentType(MediaType.APPLICATION_JSON).content(sessionBody))
                .andExpect(status().isOk()).andReturn());
        assertEquals("journey-session", snapshot.path("sessionId").asText());
        assertEquals(7L, snapshot.path("resumeId").asLong());
        assertEquals(questionId, snapshot.path("questionId").asLong());
        assertTrue(snapshot.path("questions").asText().contains("Redis 如何保证缓存一致性"));
        assertFalse(snapshot.path("planJson").asText().isBlank());

        String mismatchedChat = """
                {"sessionId":"journey-session","userMessage":"这题怎么答","turnId":"turn-mismatch",
                 "questionId":"%d","experienceId":"%d"}
                """.formatted(otherQuestionId, experienceId);
        mockMvc.perform(post("/api/interviews/chat-session")
                        .contentType(MediaType.APPLICATION_JSON).content(mismatchedChat))
                .andExpect(status().isBadRequest());

        JsonNode turns = json(mockMvc.perform(get("/api/interviews/chat-sessions/journey-session/turns"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(0, turns.size());

        JsonNode tools = json(mockMvc.perform(get("/api/tools")).andExpect(status().isOk()).andReturn());
        assertEquals(6, tools.size());
        assertTrue(tools.findValuesAsText("name").contains("code_run"));

        String mcpCall = """
                {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{
                  "name":"sspoffer_code_run","arguments":{"language":"java","code":"class Main {}"}}}
                """;
        JsonNode denied = json(mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer secret")
                        .contentType(MediaType.APPLICATION_JSON).content(mcpCall))
                .andExpect(status().isForbidden()).andReturn());
        String approvalId = denied.path("error").path("data").path("approvalId").asText();
        assertFalse(approvalId.isBlank());

        mockMvc.perform(post("/api/mcp/approvals/{id}/approve", approvalId)
                        .header("X-MCP-Approval", "approve"))
                .andExpect(status().isOk());

        String mismatchedCall = mcpCall.replace("class Main {}", "print(1)");
        JsonNode mismatch = json(mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer secret")
                        .header("X-MCP-Approval", approvalId)
                        .contentType(MediaType.APPLICATION_JSON).content(mismatchedCall))
                .andExpect(status().isForbidden()).andReturn());
        assertTrue(mismatch.path("error").path("message").asText().contains("does not match"));
    }

    @Test
    void approvalShouldPersistAndBeConsumedOnceInDatabase() throws Exception {
        JsonNode arguments = objectMapper.readTree("{\"code\":\"class Main {}\",\"language\":\"java\"}");
        McpAccessException pending = assertThrows(McpAccessException.class,
                () -> approvalService.authorize("client-a", "sspoffer_code_run", arguments, ""));
        String approvalId = String.valueOf(((java.util.Map<?, ?>) pending.getData()).get("approvalId"));

        approvalService.approve(approvalId, "approve");
        assertEquals("APPROVED", approvalRepository.findById(approvalId).orElseThrow().getStatus());

        approvalService.authorize("client-a", "sspoffer_code_run", arguments, approvalId);
        assertEquals("CONSUMED", approvalRepository.findById(approvalId).orElseThrow().getStatus());
        assertThrows(McpAccessException.class,
                () -> approvalService.authorize("client-a", "sspoffer_code_run", arguments, approvalId));
    }

    private JsonNode json(MvcResult result) throws Exception {
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        assertNotNull(node);
        return node;
    }
}
