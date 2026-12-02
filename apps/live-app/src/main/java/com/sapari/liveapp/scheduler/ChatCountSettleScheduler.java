package com.sapari.liveapp.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.sapari.live.port.SettleChatCountsUseCase;

/**
 * 종료된 방의 채팅 수 확정 트리거(1분 간격).
 *
 * <p><b>분산 락을 걸지 않는다.</b> 쓰기가 미확정 방에만 쓰는 조건부 UPDATE 라 인스턴스마다 돌아도 결과가 같고,
 * ShedLock 의 {@code lock-at-least-for}(1m) 가드가 1분 주기와 맞지 않는다. 비용은 인스턴스 수만큼의 채팅 수 조회다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "live.chat-count.settle.enabled", havingValue = "true", matchIfMissing = true)
public class ChatCountSettleScheduler {

    private final SettleChatCountsUseCase settleChatCountsUseCase;

    @Scheduled(fixedDelayString = "${live.chat-count.settle.interval:PT1M}",
            initialDelayString = "${live.chat-count.settle.interval:PT1M}")
    public void run() {
        try {
            settleChatCountsUseCase.settle();
        } catch (RuntimeException e) {
            // 정리 잡 트리거와 같은 판단 — 스케줄러가 최상위라 던져도 받을 곳이 없다. 다음 회차가 남은 방부터 센다.
            log.error("채팅 수 확정 실패 — 이번 회차 건너뜀", e);
        }
    }
}
