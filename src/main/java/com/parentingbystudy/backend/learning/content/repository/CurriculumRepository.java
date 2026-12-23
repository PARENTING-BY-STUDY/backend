package com.parentingbystudy.backend.learning.content.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class CurriculumRepository {

    private final JdbcClient jdbcClient;

    // 저장 전 중복 확인. 소주제가 있으면 다시 만들지 않는다. (DOC-API-013)
    public boolean existsBySourceId(long sourceId) {
        return jdbcClient.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM tbl_subtopic WHERE source_id = :sourceId
                )
                """)
                .param("sourceId", sourceId)
                .query(Boolean.class)
                .single();
    }

    // 소주제 1개와 개념 연결을 저장하고 새 소주제 ID를 반환한다. (DOC-API-013)
    public long insertSubtopic(long sourceId, int sortNo, String title, List<String> conceptKeys) {
        long subtopicId = jdbcClient.sql("""
                INSERT INTO tbl_subtopic (source_id, subtopic_title, sort_no)
                VALUES (:sourceId, :title, :sortNo)
                RETURNING subtopic_id
                """)
                .param("sourceId", sourceId)
                .param("title", title)
                .param("sortNo", sortNo)
                .query(Long.class)
                .single();

        // 콘텐츠 생성(AI-API-003)이 이 연결로 소주제의 개념을 찾는다.
        for (String conceptKey : conceptKeys) {
            jdbcClient.sql("""
                    INSERT INTO tbl_subtopic_concept (subtopic_id, concept_key)
                    VALUES (:subtopicId, :conceptKey)
                    """)
                    .param("subtopicId", subtopicId)
                    .param("conceptKey", conceptKey)
                    .update();
        }

        return subtopicId;
    }
}
