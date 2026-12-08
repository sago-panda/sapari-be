package com.sapari.liveapp.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.sapari.live.port.PurgeRecentViewsUseCase;

/**
 * 최근 본 라이브 기록 보존 기한 트리거(하루 한 번).
 *
 * <p><b>분산 락을 걸지 않는다.</b> 기준 시각보다 오래된 행을 지우는 일이라 인스턴스마다 돌아도 결과가 같다. 비용은
 * 인스턴스 수만큼의 빈 DELETE 다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "live.recent-view.purge.enabled", havingValue = "true", matchIfMissing = true)
public class RecentViewPurgeScheduler {

    private final PurgeRecentViewsUseCase purgeRecentViewsUseCase;

    @Scheduled(cron = "${live.recent-view.purge.cron:0 30 4 * * *}")
    public void run() {
        try {
            purgeRecentViewsUseCase.purge();
        } catch (RuntimeException e) {
            // 정리 잡 트리거와 같은 판단 — 스케줄러가 최상위라 던져도 받을 곳이 없다. 다음 회차가 이어서 지운다.
            log.error("최근 본 라이브 기록 정리 실패 — 이번 회차 건너뜀", e);
        }
    }
}
