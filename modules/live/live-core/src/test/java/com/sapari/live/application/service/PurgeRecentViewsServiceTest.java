package com.sapari.live.application.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.times;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.sapari.global.time.TimeProvider;

@ExtendWith(MockitoExtension.class)
@DisplayName("최근 본 라이브 기록 정리 — 노출 기간이 지난 기록을 묶음으로 지운다")
class PurgeRecentViewsServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T04:30:00Z");

    @Mock
    private RecentViewPurgeWriter writer;

    private PurgeRecentViewsService service() {
        return new PurgeRecentViewsService(writer, new TimeProvider(Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    @Test
    @DisplayName("기준은 지금 - 90일(목록 노출 기간)이고, 묶음이 덜 차면 거기서 멈춘다")
    void deletesUntilABatchComesBackShort() {
        Instant before = NOW.minus(GetRecentLivesService.VISIBLE_PERIOD);
        given(writer.deleteBatch(before, PurgeRecentViewsService.BATCH_SIZE))
                .willReturn(PurgeRecentViewsService.BATCH_SIZE, 3);

        service().purge();

        then(writer).should(times(2)).deleteBatch(before, PurgeRecentViewsService.BATCH_SIZE);
    }

    @Test
    @DisplayName("계속 가득 차도 회차당 상한에서 멈춘다 — 처음 켤 때 쌓인 기록이 회차를 붙잡지 않게")
    void stopsAtTheRoundCap() {
        given(writer.deleteBatch(any(), anyInt())).willReturn(PurgeRecentViewsService.BATCH_SIZE);

        service().purge();

        then(writer).should(times(PurgeRecentViewsService.MAX_BATCHES)).deleteBatch(any(), anyInt());
    }
}
