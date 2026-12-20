package com.interview.assistant.service;

import com.interview.assistant.entity.InterviewExperience;
import com.interview.assistant.repository.InterviewExperienceRepository;
import com.interview.assistant.capability.ExperienceCleaningCapability;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class InterviewDataService {

    private final InterviewExperienceRepository repository;
    private final RagService ragService;
    private final ExperienceCleaningCapability experienceCleaningCapability;
    private final ExperienceQuestionService experienceQuestionService;

    public InterviewDataService(InterviewExperienceRepository repository,
                                RagService ragService,
                                ExperienceCleaningCapability experienceCleaningCapability,
                                ExperienceQuestionService experienceQuestionService) {
        this.repository = repository;
        this.ragService = ragService;
        this.experienceCleaningCapability = experienceCleaningCapability;
        this.experienceQuestionService = experienceQuestionService;
    }

    /** 保存后异步做 RAG 索引，与 saveAll 一致，避免单条保存被 Embedding 调用拖慢 1～3 秒 */
    public InterviewExperience save(InterviewExperience exp) {
        exp = experienceCleaningCapability.cleanExperience(exp);
        exp = repository.save(exp);
        experienceQuestionService.syncForExperience(exp);
        ragService.indexExperiencesAsync(List.of(exp));
        return exp;
    }

    public List<InterviewExperience> saveAll(List<InterviewExperience> experiences) {
        experiences = experiences.stream()
                .map(experienceCleaningCapability::cleanExperience)
                .toList();
        experiences = repository.saveAll(experiences);
        experiences.forEach(experienceQuestionService::syncForExperience);
        // 异步做 RAG 索引，避免上传时 AllMiniLM 首次加载/批量 embedding 导致超时 502
        ragService.indexExperiencesAsync(experiences);
        return experiences;
    }

    public List<InterviewExperience> searchByCompany(String company) {
        return repository.findByCompany(company);
    }

    public List<InterviewExperience> searchByCompanyAndDepartment(String company, String department) {
        return repository.findByCompanyAndDepartment(company, department);
    }

    public List<String> getAllCompanies() {
        return repository.findDistinctCompanies();
    }

    public List<String> getDepartmentsByCompany(String company) {
        return repository.findDistinctDepartmentsByCompany(company);
    }

    public List<InterviewExperience> search(String company, String department) {
        if (department != null && !department.isEmpty()) {
            return searchByCompanyAndDepartment(company, department);
        }
        return searchByCompany(company);
    }

    public void deleteById(Long id) {
        repository.deleteById(id);
        ragService.removeExperience(id);
        experienceQuestionService.deleteForExperience(id);
    }

    public InterviewExperience getById(Long id) {
        return id != null ? repository.findById(id).orElse(null) : null;
    }
}
