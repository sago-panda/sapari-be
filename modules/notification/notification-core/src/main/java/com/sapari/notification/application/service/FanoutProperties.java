package com.sapari.notification.application.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param batchSize 묶음 하나의 사용자 수(경계 계산 기준). 자리값 1,000 — 1인당 기기 1.2 면 묶음당 약 1,200기기.
 * @param lease     꺼낸 묶음의 리스. 펼치는 쪽이 죽었을 때 다시 꺼내기까지의 시간이다. 자리값 — 펼치는 쪽이
 *                  K명을 처리하는 p99 × 3 이상으로 정한다(아직 재지 않았다).
 * @param devicesPerUser 남은 기기 수 추정에 쓰는 1인당 기기 수. 자리값 1.2 — 운영 분포는 아직 재지 않았다.
 * @param minShare  레인 예산 중 EDF 맨 앞이 아닌 계획에 돌아가며 주는 몫. 자리값 0.1.
 */
@ConfigurationProperties("sapari.notification.fanout")
public record FanoutProperties(@DefaultValue("1000") int batchSize, @DefaultValue("30s") Duration lease,
                               @DefaultValue("1.2") double devicesPerUser, @DefaultValue("0.1") double minShare) {

    public FanoutProperties {
        if (batchSize < 1) {
            throw new IllegalStateException("sapari.notification.fanout.batch-size 는 1 이상이어야 한다: " + batchSize);
        }
        if (devicesPerUser <= 0) {
            throw new IllegalStateException("sapari.notification.fanout.devices-per-user 는 0 보다 커야 한다: "
                    + devicesPerUser);
        }
        if (minShare < 0 || minShare >= 1) {
            throw new IllegalStateException("sapari.notification.fanout.min-share 는 [0, 1) 이어야 한다: " + minShare);
        }
        if (lease.isZero() || lease.isNegative()) {
            throw new IllegalStateException("sapari.notification.fanout.lease 는 0 보다 커야 한다: " + lease);
        }
    }
}
