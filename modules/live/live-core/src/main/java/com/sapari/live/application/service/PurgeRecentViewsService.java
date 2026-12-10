package com.sapari.live.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.time.Instant;

import org.springframework.stereotype.Service;

import com.sapari.global.time.TimeProvider;
import com.sapari.live.port.PurgeRecentViewsUseCase;

/**
 * 노출 기간({@link GetRecentLivesService#VISIBLE_PERIOD})이 지난 최근 본 라이브 기록을 지운다(SPR-208). 회원별 시청
 * 이력이라 목록에서 빼는 것만으로는 부족하다.
 *
 * <p>묶음마다 따로 커밋한다({@link RecentViewPurgeWriter}) — 회차가 중간에 멈춰도 지운 만큼은 남고, 다음 회차가 이어서 지운다. 회차당
 * {@link #MAX_BATCHES} 묶음까지만 지워 처음 켤 때 쌓인 기록이 한 회차를 길게 붙잡지 않게 한다.
 *
 * <p>탈퇴 회원의 기록은 지우지 않는다 — 탈퇴를 이 도메인에 알리는 이벤트가 아직 없다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PurgeRecentViewsService implements PurgeRecentViewsUseCase {

    static final int BATCH_SIZE = 1000;
    static final int MAX_BATCHES = 100;

    private final RecentViewPurgeWriter recentViewPurgeWriter;
    private final TimeProvider timeProvider;

    @Override
    public void purge() {
        Instant before = timeProvider.now().minus(GetRecentLivesService.VISIBLE_PERIOD);
        int deleted = 0;
        for (int batch = 0; batch < MAX_BATCHES; batch++) {
            int n = recentViewPurgeWriter.deleteBatch(before, BATCH_SIZE);
            deleted += n;
            if (n < BATCH_SIZE) {
                log.info("최근 본 라이브 기록 정리 완료. 기준={}, 삭제={}", before, deleted);
                return;
            }
        }
        log.warn("최근 본 라이브 기록 정리 — 회차 상한에 닿아 남은 기록은 다음 회차로. 기준={}, 삭제={}", before, deleted);
    }
}
