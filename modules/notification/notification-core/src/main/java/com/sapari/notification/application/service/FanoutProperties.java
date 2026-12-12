package com.sapari.notification.application.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param batchSize 묶음 하나의 사용자 수(경계 계산 기준). 자리값 1,000 — 1인당 기기 1.2 면 묶음당 약 1,200기기.
 * @param lease     꺼낸 묶음의 리스. 펼치는 쪽이 죽었을 때 다시 꺼내기까지의 시간이다. 자리값 — 펼치는 쪽이
 *                  K명을 처리하는 p99 × 3 이상으로 정한다(아직 재지 않았다).
 */
@ConfigurationProperties("sapari.notification.fanout")
public record FanoutProperties(@DefaultValue("1000") int batchSize, @DefaultValue("30s") Duration lease) {

    public FanoutProperties {
        if (batchSize < 1) {
            throw new IllegalStateException("sapari.notification.fanout.batch-size 는 1 이상이어야 한다: " + batchSize);
        }
        if (lease.isZero() || lease.isNegative()) {
            throw new IllegalStateException("sapari.notification.fanout.lease 는 0 보다 커야 한다: " + lease);
        }
    }
}
