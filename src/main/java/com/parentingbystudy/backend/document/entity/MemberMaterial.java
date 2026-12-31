package com.parentingbystudy.backend.document.entity;

import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

// 회원별 학습 자료의 보유 관계와 삭제·잠금 상태를 관리하는 과목 Entity
@Getter
@Entity
@Table(
        name = "tbl_member_material",
        // 동일 회원의 동일한 학습 자료 중복 등록 방지
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uq_16_1",
                        columnNames = {"member_id", "source_id"}
                )
        }

)
public class MemberMaterial {
    // 회원 과목의 고유 번호 (DB 자동 생성)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "material_id")
    private Long materialId;

    // 다른 도메인인 회원은 ID로 참조한다.
    @Column(name = "member_id", nullable = false, updatable = false)
    private Long memberId;

    // 여러 회원 과목이 하나의 공통 원본 자료를 공유한다.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_id", nullable = false, updatable = false)
    private Source source;

    // 과목 표시 이름 (최초 등록 시 업로드한 파일명)
    @Column(name = "material_name", nullable = false, columnDefinition = "text")
    private String materialName;

    // 최초 등록 시각은 삭제한 과목을 복원해도 유지한다.
    @Column(name = "registered_at", nullable = false, updatable = false)
    private Instant registeredAt;

    // 과목 삭제 시각 (보유 중인 과목은 null)
    @Column(name = "removed_at")
    private Instant removedAt;

    // 구독 만료에 따른 보관 한도 초과 잠금 여부
    @Column(name = "quota_locked", nullable = false)
    private boolean quotaLocked;

    // JPA 조회용 기본 생성자. 검증 없이 객체를 생성하는 것을 제한
    protected MemberMaterial() {
    }

    // 신규 회원 과목의 입력값을 검증하고 객체를 생성한다.
    public MemberMaterial(Long memberId, Source source, String materialName, Instant registeredAt) {

        if (memberId == null || memberId <= 0) {
            throw new IllegalArgumentException("회원 번호는 양수여야 합니다.");
        }

        if (source == null) {
            throw new IllegalArgumentException("공통 학습 자료는 필수입니다.");
        }

        if (materialName == null || materialName.isBlank()) {
            throw new IllegalArgumentException("과목 이름은 필수입니다.");
        }

        if (registeredAt == null) {
            throw new IllegalArgumentException("과목 등록 시각은 필수입니다.");
        }

        this.memberId = memberId;
        this.source = source;
        this.materialName = materialName;
        this.registeredAt = registeredAt;
    }

    // 삭제한 과목인지 확인한다.
    public boolean isRemoved() {
        return removedAt != null;
    }

    // 삭제한 과목 복원 (한도 확인 후 호출, 이전 한도 잠금 해제)
    public void restore() {
        this.removedAt = null;
        this.quotaLocked = false;
    }

    // 과목 삭제 (진도와 최초 등록 시각은 유지)
    public void remove(Instant now) {
        if (now == null) {
            throw new IllegalArgumentException("과목 삭제 시 삭제 시각은 null일 수 없습니다.");
        }

        if (isRemoved()) {
            throw new IllegalStateException("이미 삭제한 과목입니다.");
        }

        this.removedAt = now;
    }
}
