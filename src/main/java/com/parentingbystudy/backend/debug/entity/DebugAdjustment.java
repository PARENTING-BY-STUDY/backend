package com.parentingbystudy.backend.debug.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Entity
@Table(name = "tbl_debug_adjustment")
public class DebugAdjustment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "debug_adjustment_id")
    private Long debugAdjustmentId;

    @Column(name = "daughter_id", nullable = false)
    private long daughterId;

    @Column(name = "field_code", nullable = false, length = 24)
    private String fieldCode;

    @Column(name = "before_value", columnDefinition = "text")
    private String beforeValue;

    @Column(name = "after_value", columnDefinition = "text")
    private String afterValue;

    @Column(name = "request_id", nullable = false, unique = true)
    private UUID requestId;

    @Column(name = "request_fingerprint", nullable = false, columnDefinition = "text")
    private String requestFingerprint;

    @Column(name = "response_body", nullable = false, columnDefinition = "text")
    private String responseBody;

    @Column(name = "adjusted_at", nullable = false)
    private Instant adjustedAt;

    protected DebugAdjustment() {
    }

    public DebugAdjustment(long daughterId, String fieldCode, String beforeValue, String afterValue, UUID requestId,
                           String requestFingerprint, String responseBody, Instant adjustedAt) {
        this.daughterId = daughterId;
        this.fieldCode = fieldCode;
        this.beforeValue = beforeValue;
        this.afterValue = afterValue;
        this.requestId = requestId;
        this.requestFingerprint = requestFingerprint;
        this.responseBody = responseBody;
        this.adjustedAt = adjustedAt;
    }
}
