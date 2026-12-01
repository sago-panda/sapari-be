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
    @DisplayName("종료 1분 전까지 끝난 후보를 세어 확정하고, 확정한 수를 돌려준다")
    void settlesCandidates() {
        given(timeProvider.now()).willReturn(NOW);
        given(repository.findChatCountCandidates(NOW.minusSeconds(60), SettleChatCountsService.BATCH_SIZE))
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
    @DisplayName("채팅 저장소 장애는 0 으로 확정하지 않고 회차를 멈춰 던진다 — 앞서 확정한 방은 남는다")
    void unavailableStopsRoundWithoutWritingZero() {
        given(timeProvider.now()).willReturn(NOW);
        given(repository.findChatCountCandidates(any(), anyInt())).willReturn(List.of(first, second));
        given(counter.countMessages(first)).willReturn(5L);
        given(writer.settle(first, 5, NOW)).willReturn(true);
        ChatCountUnavailableException failure = new ChatCountUnavailableException(new RuntimeException("mongo down"));
        given(counter.countMessages(second)).willThrow(failure);

        assertThatThrownBy(service::settle).isSameAs(failure);
        verify(writer).settle(first, 5, NOW);
        verify(writer, never()).settle(eq(second), anyInt(), any());
    }

    @Test
    @DisplayName("integer 를 넘는 수는 상한으로 자른다 — 던지면 그 방이 맨 앞에 남아 매 회차를 막는다")
    void clampsToColumnRange() {
        assertThat(SettleChatCountsService.toColumn(7L)).isEqualTo(7);
        assertThat(SettleChatCountsService.toColumn(Integer.MAX_VALUE + 1L)).isEqualTo(Integer.MAX_VALUE);
    }
}
