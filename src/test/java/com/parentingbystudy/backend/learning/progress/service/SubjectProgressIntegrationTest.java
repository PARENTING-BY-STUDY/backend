package com.parentingbystudy.backend.learning.progress.service;

import com.parentingbystudy.backend.document.entity.FileFormat;
import com.parentingbystudy.backend.document.entity.MemberMaterial;
import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.repository.MemberMaterialRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 회원 과목 진도 생성 통합 테스트 (DOC-API-012, DOC-API-013)
@SpringBootTest(properties = "app.jwt.secret=subject-progress-integration-test-32bytes")
class SubjectProgressIntegrationTest {

    // 공통 TestcontainersConfiguration은 상위 패키지 전용이라 같은 이미지로 따로 띄운다.
    @TestConfiguration(proxyBeanMethods = false)
    static class Config {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17")
                    .asCompatibleSubstituteFor("postgres"));
        }
    }

    @Autowired
    SubjectProgressService service;
    @Autowired
    SourceRepository sources;
    @Autowired
    MemberMaterialRepository materials;
    @Autowired
    JdbcTemplate jdbc;

    // 9-1. 두 번 불러도 진도 1행, 현재 소주제·완료 시각은 비어 있음
    @Test
    void createsOneProgressPerMaterial() {
        long materialId = material();

        service.createProgress(materialId);
        service.createProgress(materialId);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_subject_progress WHERE material_id = ?", Integer.class, materialId))
                .isEqualTo(1);
        Map<String, Object> progress = jdbc.queryForMap(
                "SELECT current_subtopic_id, completed_at FROM tbl_subject_progress WHERE material_id = ?", materialId);
        assertThat(progress.get("current_subtopic_id")).isNull();
        assertThat(progress.get("completed_at")).isNull();
    }

    // 9-2. 없는 회원 과목 → FK 위반 (업로드가 이 예외로 전체 롤백)
    @Test
    void rejectsUnknownMaterial() {
        assertThatThrownBy(() -> service.createProgress(-1L))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // 회원 1명 + 공통 원본 1개 + 회원 과목 1개
    private long material() {
        String unique = UUID.randomUUID().toString().replace("-", "");
        Long memberId = jdbc.queryForObject("""
                INSERT INTO tbl_member (email, nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
                VALUES (?, '진도', now(), now(), now())
                RETURNING member_id
                """, Long.class, unique + "@example.test");
        Source source = sources.save(new Source(unique.repeat(2), FileFormat.PDF, 100, 1, "test.pdf"));
        return materials.save(new MemberMaterial(memberId, source, "test.pdf", Instant.now())).getMaterialId();
    }
}