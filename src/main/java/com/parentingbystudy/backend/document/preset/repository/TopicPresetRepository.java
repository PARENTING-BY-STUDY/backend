package com.parentingbystudy.backend.document.preset.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class TopicPresetRepository {

    private final JdbcClient jdbcClient;

    public List<PresetRow> findAllPresets() {
        return jdbcClient.sql("""
                        SELECT preset_id, preset_name
                        FROM tbl_source_preset
                        ORDER BY preset_id
                        """)
                .query((row, rowNumber) -> new PresetRow(row.getInt("preset_id"), row.getString("preset_name")))
                .list();
    }

    public record PresetRow(int presetId, String presetName) {
    }
}
