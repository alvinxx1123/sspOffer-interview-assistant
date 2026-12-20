package com.interview.assistant.service;

import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class InterviewCoachAgentService {

    private final ChatLanguageModel coachModel;
    private final RagService ragService;
    private final SkillPackService skillPackService;

    public InterviewCoachAgentService(@Qualifier("interviewChatModel") ChatLanguageModel coachModel,
                                      RagService ragService,
                                      SkillPackService skillPackService) {
        this.coachModel = coachModel;
        this.ragService = ragService;
        this.skillPackService = skillPackService;
    }

    public interface AnswerAgent {
        @SystemMessage("""
            角色：你是资深面试答疑教练。
            任务：给出某道面试题的参考答案要点，面向候选人复习。
            要求：只给核心要点，尽量结构化（1)(2)(3)），控制在 250 字以内；不要长篇大论；不要开场白。
            格式：禁止使用 markdown 符号，例如 *、**、#、-；直接使用普通中文分点。
            """)
        @UserMessage("""
            题目：{{question}}

            候选人简历要点：
            {{resume}}

            相关面经参考（可能为空）：
            {{rag}}

            【答题点评补充规则】
            {{evaluation_skill}}

            请给参考答案要点：
            """)
        String answer(@V("question") String question, @V("resume") String resume, @V("rag") String rag,
                      @V("evaluation_skill") String evaluation_skill);
    }

    public interface FollowupAgent {
        @SystemMessage("""
            角色：你是大厂面试官。
            任务：根据题目与候选人回答，生成 2-4 个更狠的追问（Why/How/边界/故障）。
            要求：每条追问 40 字以内；只输出编号列表；不要开场白。
            """)
        @UserMessage("""
            题目：{{question}}

            候选人回答：
            {{answer}}

            相关面经参考（可能为空）：
            {{rag}}

            【面试流程补充规则】
            {{flow_skill}}

            输出追问：
            """)
        String followups(@V("question") String question, @V("answer") String answer, @V("rag") String rag,
                         @V("flow_skill") String flow_skill);
    }

    private volatile AnswerAgent answerAgent;
    private volatile FollowupAgent followupAgent;

    private AnswerAgent answerAgent() {
        if (answerAgent == null) {
            synchronized (this) {
                if (answerAgent == null) {
                    answerAgent = AiServices.builder(AnswerAgent.class).chatLanguageModel(coachModel).build();
                }
            }
        }
        return answerAgent;
    }

    private FollowupAgent followupAgent() {
        if (followupAgent == null) {
            synchronized (this) {
                if (followupAgent == null) {
                    followupAgent = AiServices.builder(FollowupAgent.class).chatLanguageModel(coachModel).build();
                }
            }
        }
        return followupAgent;
    }

    public String answerQuestion(String question, String resume, String company, String department) {
        String rag = buildRag(question, company, department);
        String evaluationSkill = skillPackService.getPromptAddendum("interview-evaluation-skill");
        return answerAgent().answer(question, truncate(resume, 1500), rag, evaluationSkill);
    }

    public String generateFollowups(String question, String answer, String company, String department) {
        String rag = buildRag(question + " " + answer, company, department);
        String flowSkill = skillPackService.getPromptAddendum("interview-flow-skill");
        return followupAgent().followups(question, truncate(answer, 1500), rag, flowSkill);
    }

    private String buildRag(String query, String company, String department) {
        String c = (company != null && !company.isBlank()) ? company.trim() : null;
        String d = (department != null && !department.isBlank()) ? department.trim() : null;
        List<String> relevant = ragService.search(query, c, d, 5);
        if (relevant.isEmpty()) return "";
        return String.join("\n\n---\n\n", relevant.stream().map(t -> t.length() > 500 ? t.substring(0, 500) + "..." : t).toList());
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) + "..." : s;
    }
}
