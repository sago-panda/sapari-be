package com.sapari.apiapp.sessionrevocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.sapari.common.securityjwt.store.SessionRevocationStore;
import com.sapari.global.time.TimeProvider;

@DisplayName("폐기 저장소 — 이 앱의 폐기를 먼저 하고, 폐기한 세션마다 알림을 큐에 넣는다")
class NotifyingSessionRevocationStoreTest {

    private static final Instant NOW = Instant.parse("2026-12-06T09:00:00Z");
    private static final Duration ACCESS = Duration.ofSeconds(900);

    private final SessionRevocationStore delegate = mock(SessionRevocationStore.class);
    private final SessionRevocationOutbox outbox = mock(SessionRevocationOutbox.class);
    private final NotifyingSessionRevocationStore store = new NotifyingSessionRevocationStore(
            delegate, outbox, ACCESS, new TimeProvider(Clock.fixed(NOW, ZoneOffset.UTC)));

    @Test
    @DisplayName("세션 하나 폐기 → 폐기 뒤 exp = 지금 + access 수명으로 큐에 넣는다")
    void revokeEnqueuesAfterRevoking() {
        UUID sessionId = UUID.randomUUID();

        store.revoke(sessionId);

        InOrder order = inOrder(delegate, outbox);
        order.verify(delegate).revoke(sessionId);
        order.verify(outbox).enqueue(sessionId, NOW.plus(ACCESS), NOW);
    }

    @Test
    @DisplayName("전체 폐기(탈퇴) → 폐기한 세션마다 큐에 넣는다")
    void revokeAllEnqueuesEachSession() {
        UUID userId = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(delegate.revokeAll(userId)).thenReturn(List.of(first, second));

        assertThat(store.revokeAll(userId)).containsExactly(first, second);

        verify(outbox).enqueue(first, NOW.plus(ACCESS), NOW);
        verify(outbox).enqueue(second, NOW.plus(ACCESS), NOW);
    }

    @Test
    @DisplayName("폐기가 실패하면 큐에 넣지 않는다")
    void failedRevokeIsNotAnnounced() {
        UUID sessionId = UUID.randomUUID();
        org.mockito.Mockito.doThrow(new IllegalStateException("redis down")).when(delegate).revoke(sessionId);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> store.revoke(sessionId))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(outbox);
    }

    @Test
    @DisplayName("다른 존이 보낸 폐기(revokeUntil)는 다시 알리지 않는다")
    void receivedRevocationIsNotEchoed() {
        store.revokeUntil(UUID.randomUUID(), NOW.plus(ACCESS));

        verify(delegate).revokeUntil(any(), any());
        verifyNoInteractions(outbox);
    }
}
