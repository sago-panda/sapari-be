package com.sapari.live.application.service;

import lombok.RequiredArgsConstructor;

import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sapari.live.domain.repository.RecentViewRepository;

/**
 * 최근 본 기록 삭제 한 묶음의 트랜잭션 경계. {@link PurgeRecentViewsService} 가 묶음마다 부른다 — 회차 전체를 한
 * 트랜잭션으로 묶지 않으려고 따로 둔다({@link ChatCountWriter} 와 같은 이유).
 */
@Service
@RequiredArgsConstructor
public class RecentViewPurgeWriter {

    private final RecentViewRepository recentViewRepository;

    /** @return 지운 행 수 */
    @Transactional
    public int deleteBatch(Instant before, int limit) {
        return recentViewRepository.deleteViewedBefore(before, limit);
    }
}
