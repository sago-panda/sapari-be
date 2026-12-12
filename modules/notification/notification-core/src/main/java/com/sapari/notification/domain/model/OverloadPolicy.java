package com.sapari.notification.domain.model;

import java.time.Duration;

/**
 * 과부하 단계 판정의 자리값.
 *
 * @param raiseAfter  올리기 조건이 이만큼 이어지면 한 단계 올린다(자리값 30초)
 * @param lowerAfter  내리기 조건이 이만큼 이어지면 한 단계 내린다(자리값 60초)
 * @param rampUp      내린 뒤 이 동안은 올리지 않는다(자리값 60초)
 * @param bulkMax     B_max(기기/s) — 단계 2 → 1 의 여유 조건
 * @param campaignMax C_max(기기/s) — 단계 1 → 0 의 여유 조건
 */
public record OverloadPolicy(Duration raiseAfter, Duration lowerAfter, Duration rampUp, double bulkMax,
                             double campaignMax) {
}
