package com.sapari.notification.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * 진행기가 이번 회차에 볼 계획(ACTIVE, 마감 전).
 *
 * @param nextBatchNo        아직 만들지 않은 다음 묶음 번호. null 이면 묶음이 다 있다
 * @param dispatchedBatches  펼치기를 마친 묶음 수 — 남은 인원 추정에 쓴다
 */
public record ActivePlan(UUID planId, FanoutLane lane, String type, UUID audienceRef, Instant deadline,
                         String payload, Integer nextBatchNo, int dispatchedBatches) {
}
