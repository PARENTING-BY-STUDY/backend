package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Chapter;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Link;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LearningNoteServiceTest {

    @Test
    void linksRequireAnUnlockedEarlierChapterAndKeepDescriptions() {
        var chapters = List.of(new Chapter("90", 1, List.of()), new Chapter("20", 3, List.of()),
                new Chapter("10", 4, List.of()));
        var prior = new Link("90", "PREREQUISITE", "확산과 삼투");
        var candidates = List.of(prior, prior, new Link("80", "PREREQUISITE", "미공개"),
                new Link("20", "PREREQUISITE", "현재"), new Link("10", "PREREQUISITE", "이후"));
        assertEquals(List.of(prior), LearningNoteService.previousLinks(chapters, "20", candidates));
        assertTrue(LearningNoteService.previousLinks(chapters, "90", candidates).isEmpty());
        assertTrue(LearningNoteService.previousLinks(chapters, "80", candidates).isEmpty());
    }
}
