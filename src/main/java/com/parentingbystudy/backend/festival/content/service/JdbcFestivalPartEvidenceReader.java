package com.parentingbystudy.backend.festival.content.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

// document 도메인 Service 머지 전 tbl_festival_part_evidence와 원문 근거 위치·청크 읽기 전용 조회 구현체 (FES-API-014)
@Component
@RequiredArgsConstructor
public class JdbcFestivalPartEvidenceReader implements FestivalPartEvidenceReader {

    private static final String FIND_EVIDENCES_SQL = """
            SELECT DISTINCT ON (pe.part_id)
                   pe.part_id,
                   mm.material_id AS document_id,
                   mm.material_name AS document_name,
                   sl.page_no,
                   sl.line_start,
                   sl.line_end,
                   sl.heading,
                   sl.paragraph_no,
                   sc.chunk_text
              FROM tbl_festival_part_evidence pe
              JOIN tbl_source_locator sl
                ON sl.locator_id = pe.locator_id
              JOIN tbl_member_material mm
                ON mm.source_id = sl.source_id
               AND mm.member_id = :memberId
              LEFT JOIN LATERAL (
                   SELECT c.chunk_text
                     FROM tbl_source_chunk c
                    WHERE c.locator_id = sl.locator_id
                    ORDER BY c.chunk_id ASC
                    LIMIT 1
              ) sc ON TRUE
             WHERE pe.part_id IN (:partIds)
             ORDER BY pe.part_id ASC, pe.locator_id ASC
            """;

    private final JdbcClient jdbcClient;

    @Override
    public Map<Long, FestivalPartEvidenceSnapshot> findByMemberIdAndPartIds(Long memberId, List<Long> partIds) {
        if (partIds == null || partIds.isEmpty()) {
            return Map.of();
        }

        List<FestivalPartEvidenceSnapshot> rows = jdbcClient.sql(FIND_EVIDENCES_SQL)
                .param("memberId", memberId)
                .param("partIds", partIds)
                .query((rs, rowNum) -> {
                    Long partId = rs.getLong("part_id");
                    String documentId = String.valueOf(rs.getLong("document_id"));
                    String documentName = rs.getString("document_name");
                    Integer pageNo = rs.getObject("page_no", Integer.class);
                    Integer lineStart = rs.getObject("line_start", Integer.class);
                    Integer lineEnd = rs.getObject("line_end", Integer.class);
                    String heading = rs.getString("heading");
                    Integer paragraphNo = rs.getObject("paragraph_no", Integer.class);
                    String chunkText = rs.getString("chunk_text");

                    return new FestivalPartEvidenceSnapshot(
                            partId,
                            documentId,
                            documentName == null ? "" : documentName,
                            formatLocator(pageNo, lineStart, lineEnd, heading, paragraphNo),
                            chunkText == null ? "" : chunkText
                    );
                })
                .list();

        Map<Long, FestivalPartEvidenceSnapshot> result = new HashMap<>(rows.size());
        for (FestivalPartEvidenceSnapshot row : rows) {
            result.put(row.partId(), row);
        }
        return result;
    }

    static String formatLocator(
            Integer pageNo,
            Integer lineStart,
            Integer lineEnd,
            String heading,
            Integer paragraphNo
    ) {
        List<String> tokens = new ArrayList<>();
        if (pageNo != null) {
            tokens.add("p." + pageNo);
        } else if (heading != null && !heading.isBlank()) {
            tokens.add(heading.trim());
        }
        if (lineStart != null) {
            if (lineEnd == null || lineEnd.equals(lineStart)) {
                tokens.add(lineStart + "줄");
            } else {
                tokens.add(lineStart + "~" + lineEnd + "줄");
            }
        }
        if (tokens.isEmpty() && paragraphNo != null) {
            tokens.add(paragraphNo + "문단");
        } else if (pageNo == null && lineStart == null && paragraphNo != null) {
            tokens.add(paragraphNo + "문단");
        }
        return String.join(" · ", tokens);
    }
}
