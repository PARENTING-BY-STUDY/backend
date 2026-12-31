package com.parentingbystudy.backend.document.preset.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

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

    public Optional<PresetSource> findPresetSource(int presetId) {
        return jdbcClient.sql("""
                        SELECT preset_id, source_id, preset_name
                        FROM tbl_source_preset
                        WHERE preset_id = :presetId
                        """)
                .param("presetId", presetId)
                .query((row, rowNumber) -> new PresetSource(
                        row.getInt("preset_id"), row.getLong("source_id"), row.getString("preset_name")))
                .optional();
    }

    // 과목과 프리셋 연결 (이미 연결된 과목은 그대로 유지)
    public void linkMaterial(long materialId, int presetId) {
        jdbcClient.sql("""
                        INSERT INTO tbl_member_material_preset (material_id, preset_id)
                        VALUES (:materialId, :presetId)
                        ON CONFLICT (material_id) DO NOTHING
                        """)
                .param("materialId", materialId)
                .param("presetId", presetId)
                .update();
    }

    public record PresetSource(int presetId, long sourceId, String presetName) {
    }

    public record PresetRow(int presetId, String presetName) {
    }
}
