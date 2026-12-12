package com.sapari.notification.application.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param batchSize 묶음 하나의 사용자 수(경계 계산 기준). 자리값 1,000 — 1인당 기기 1.2 면 묶음당 약 1,200기기.
 */
@ConfigurationProperties("sapari.notification.fanout")
public record FanoutProperties(@DefaultValue("1000") int batchSize) {

    public FanoutProperties {
        if (batchSize < 1) {
            throw new IllegalStateException("sapari.notification.fanout.batch-size 는 1 이상이어야 한다: " + batchSize);
        }
    }
}
