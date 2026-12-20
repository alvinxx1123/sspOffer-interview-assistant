package com.interview.assistant.config;

import dev.langchain4j.data.segment.TextSegment;

import java.util.List;

public interface InterviewSegmentStore {

    void removeByExperienceId(Long experienceId);

    void clear();

    List<TextSegment> allSegments();

    long segmentCount();
}
