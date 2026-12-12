package com.sapari.notification.infrastructure.persistence.entity;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 팬아웃 계획. 쓰기는 조건부 네이티브 문장(FanoutPlanJpaRepository)이라 이 매핑은 읽기 전용이다. */
@Entity
@Table(name = "fanout_plans", schema = "notification_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FanoutPlanEntity {

    @Id
    @Column(name = "plan_id")
    private UUID planId;

    @Column(name = "lane", nullable = false)
    private String lane;

    @Column(name = "type", nullable = false)
    private String type;

    @Column(name = "audience_ref")
    private UUID audienceRef;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "deadline", nullable = false)
    private Instant deadline;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false)
    private String payload;

    @Column(name = "next_batch_no")
    private Integer nextBatchNo;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
