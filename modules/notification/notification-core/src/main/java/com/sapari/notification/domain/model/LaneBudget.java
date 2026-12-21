package com.sapari.notification.domain.model;

/**
 * 한 회차에 레인이 쓸 수 있는 양. 리더의 레인 버킷이 정한다.
 *
 * @param batches           이번 회차에 꺼낼 수 있는 묶음 수
 * @param devicesPerSecond  레인 몫(기기/s) — 계획을 끝낼 수 있는가 판정의 분모
 */
public record LaneBudget(int batches, double devicesPerSecond) {

    public LaneBudget {
        if (batches < 0 || devicesPerSecond < 0) {
            throw new IllegalArgumentException("음수 예산: " + batches + ", " + devicesPerSecond);
        }
    }
}
