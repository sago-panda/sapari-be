package com.sapari.notification.application.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * "전체 읽음" 워터마크를 DB 시각에서 얼마나 뒤로 둘지. 각 δ 는 그 출처의 행을 쓰는 트랜잭션 길이의 상한이다 —
 * 전체 읽음을 누른 순간 아직 커밋 안 된 행은 inserted_at(트랜잭션 시작 시각)이 워터마크보다 앞일 수 있어서,
 * δ 가 짧으면 커밋된 뒤 읽음으로 삼켜진다. 길면 누르기 직전 δ 안에 들어온 행이 안 읽음으로 남는다(안전한 쪽).
 *
 * @param personalReadDelta   개인 알림. 자리값 5초 — 개인 알림 쓰기는 문장 하나로 커밋한다.
 * @param broadcastsReadDelta 브로드캐스트. 기본값이 없다 — 쓰는 트랜잭션의 문장 수 상한 × statement_timeout +
 *                            여유로 정하는데, statement_timeout 운영값이 아직 없어서 짐작으로 두지 않는다.
 */
@ConfigurationProperties("sapari.notification.inbox")
public record InboxProperties(
        @DefaultValue("5s") Duration personalReadDelta,
        Duration broadcastsReadDelta
) {

    public InboxProperties {
        if (broadcastsReadDelta == null || broadcastsReadDelta.isNegative()) {
            throw new IllegalStateException(
                    "sapari.notification.inbox.broadcasts-read-delta 가 필요하다(브로드캐스트 쓰기 트랜잭션 길이의 상한).");
        }
        if (personalReadDelta.isNegative()) {
            throw new IllegalStateException("sapari.notification.inbox.personal-read-delta 는 음수일 수 없다.");
        }
    }
}
