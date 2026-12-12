package com.sapari.notification.domain.model;

import java.time.Instant;

/**
 * 과부하 판정의 메모리 상태. 리더가 든다.
 *
 * @param stage        0 정상 · 1 campaign 정지 · 2 campaign + bulk 정지
 * @param raisingSince 올리기 조건이 이어지기 시작한 시각(null = 지금 꺼져 있다)
 * @param loweringSince 내리기 조건이 이어지기 시작한 시각(null = 지금 꺼져 있다)
 * @param rampUpUntil  이 시각 전에는 올리지 않는다(null = 램프업 아님)
 */
public record OverloadState(int stage, Instant raisingSince, Instant loweringSince, Instant rampUpUntil) {

    public static final int MAX_STAGE = 2;

    public OverloadState {
        if (stage < 0 || stage > MAX_STAGE) {
            throw new IllegalArgumentException("단계는 0~" + MAX_STAGE + ": " + stage);
        }
    }

    public static OverloadState initial() {
        return resume(0);
    }

    /** 새 리더가 토픽의 마지막 단계에서 이어받는다. 시계는 처음부터 다시 센다. */
    public static OverloadState resume(int stage) {
        return new OverloadState(stage, null, null, null);
    }
}
