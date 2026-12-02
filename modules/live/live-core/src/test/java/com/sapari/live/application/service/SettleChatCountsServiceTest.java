package com.sapari.live.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.sapari.global.time.TimeProvider;
import com.sapari.live.application.port.ChatCountUnavailableException;
import com.sapari.live.application.port.LiveChatCounter;
import com.sapari.live.domain.repository.LiveRoomRepository;

class SettleChatCountsServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");

    private final LiveRoomRepository repository = mock(LiveRoomRepository.class);
    private final LiveChatCounter counter = mock(LiveChatCounter.class);
    private final TimeProvider timeProvider = mock(TimeProvider.class);
    private final ChatCountWriter writer = mock(ChatCountWriter.class);
    private final SettleChatCountsService service = new SettleChatCountsService(repository, writer, counter, timeProvider);

    private final UUID first = UUID.randomUUID();
    private final UUID second = UUID.randomUUID();

    @Test
    @DisplayName("종료 DELAY 전까지 끝난 후보를 세어 확정하고, 확정한 수를 돌려준다")
    void settlesCandidates() {
        given(timeProvider.now()).willReturn(NOW);
        given(repository.findChatCountCandidates(NOW.minus(SettleChatCountsService.DELAY), SettleChatCountsService.BATCH_SIZE))
                .willReturn(List.of(first, second));
        given(counter.countMessages(first)).willReturn(12L);
        given(counter.countMessages(second)).willReturn(0L);
        given(writer.settle(any(), anyInt(), eq(NOW))).willReturn(true);

        assertThat(service.settle()).isEqualTo(2);
        verify(writer).settle(first, 12, NOW);
        verify(writer).settle(second, 0, NOW);
    }

    @Test
    @DisplayName("다른 인스턴스가 먼저 확정한 방(0행)은 세지 않는다")
    void alreadySettledIsNotCounted() {
        given(timeProvider.now()).willReturn(NOW);
        given(repository.findChatCountCandidates(any(), anyInt())).willReturn(List.of(first));
        given(counter.countMessages(first)).willReturn(3L);
        given(writer.settle(first, 3, NOW)).willReturn(false);

        assertThat(service.settle()).isZero();
    }

    @Test
    @DisplayName("한 방을 읽지 못하면 0 으로 확정하지 않고 그 방만 건너뛴다 — 뒤의 방은 확정된다")
    void unavailableRoomIsSkippedWithoutWritingZero() {
        given(timeProvider.now()).willReturn(NOW);
        given(repository.findChatCountCandidates(any(), anyInt())).willReturn(List.of(first, second));
        given(counter.countMessages(first)).willThrow(unavailable());
        given(counter.countMessages(second)).willReturn(5L);
        given(writer.settle(second, 5, NOW)).willReturn(true);

        assertThat(service.settle()).isEqualTo(1);
        verify(writer, never()).settle(eq(first), anyInt(), any());
        verify(writer).settle(second, 5, NOW);
    }

    @Test
    @DisplayName("연달아 MAX_CONSECUTIVE_FAILURES 번 못 읽으면 저장소 장애로 보고 회차를 멈춰 던진다 — 앞서 확정한 방은 남는다")
    void consecutiveFailuresStopRound() {
        UUID settledFirst = UUID.randomUUID();
        List<UUID> failing = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        UUID afterStop = UUID.randomUUID();
        given(timeProvider.now()).willReturn(NOW);
        given(repository.findChatCountCandidates(any(), anyInt()))
                .willReturn(List.of(settledFirst, failing.get(0), failing.get(1), failing.get(2), afterStop));
        given(counter.countMessages(settledFirst)).willReturn(4L);
        given(writer.settle(settledFirst, 4, NOW)).willReturn(true);
        ChatCountUnavailableException last = unavailable();
        given(counter.countMessages(failing.get(0))).willThrow(unavailable());
        given(counter.countMessages(failing.get(1))).willThrow(unavailable());
        given(counter.countMessages(failing.get(2))).willThrow(last);

        assertThatThrownBy(service::settle).isSameAs(last);
        verify(writer).settle(settledFirst, 4, NOW);
        verify(counter, never()).countMessages(afterStop);
    }

    @Test
    @DisplayName("성공 하나가 연속 실패 수를 되돌린다 — 띄엄띄엄 실패하는 방들로는 회차가 멈추지 않는다")
    void successResetsConsecutiveFailures() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID ok = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        UUID last = UUID.randomUUID();
        given(timeProvider.now()).willReturn(NOW);
        given(repository.findChatCountCandidates(any(), anyInt())).willReturn(List.of(a, b, ok, c, last));
        given(counter.countMessages(a)).willThrow(unavailable());
        given(counter.countMessages(b)).willThrow(unavailable());
        given(counter.countMessages(ok)).willReturn(1L);
        given(counter.countMessages(c)).willThrow(unavailable());
        given(counter.countMessages(last)).willReturn(2L);
        given(writer.settle(any(), anyInt(), eq(NOW))).willReturn(true);

        assertThat(service.settle()).isEqualTo(2);
        verify(writer).settle(last, 2, NOW);
    }

    @Test
    @DisplayName("integer 를 넘는 수는 상한으로 자른다 — 던지면 그 방이 맨 앞에 남아 매 회차를 막는다")
    void clampsToColumnRange() {
        assertThat(SettleChatCountsService.toColumn(7L)).isEqualTo(7);
        assertThat(SettleChatCountsService.toColumn(Integer.MAX_VALUE + 1L)).isEqualTo(Integer.MAX_VALUE);
    }

    private static ChatCountUnavailableException unavailable() {
        return new ChatCountUnavailableException(new RuntimeException("mongo down"));
    }
}
