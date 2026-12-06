package com.sapari.apiapp.sessionrevocation;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

import com.sapari.common.securityjwt.store.SessionRevocationStore;
import com.sapari.global.time.TimeProvider;

/**
 * 이 앱의 세션 폐기를 그대로 하고, 폐기한 세션마다 live-app 알림을 큐에 넣는다(SPR-231).
 *
 * <p>로그아웃·refresh 재사용 감지·탈퇴가 모두 {@link SessionRevocationStore} 를 거치므로 여기 한 곳에서 잡는다 — 폐기
 * 경로가 새로 생겨도 이 저장소를 쓰면 알림이 따라간다. 폐기는 큐보다 먼저 끝나고, 전송은 요청 밖({@link
 * SessionRevocationNoticeSender})에서 한다. 그래서 로그아웃 응답은 live-app 상태와 상관없다.
 *
 * <p>알림의 {@code exp} 는 지금 + access 수명이다. 이 세션으로 지금까지 나간 access 토큰은 모두 그 전에 만료된다.
 */
@RequiredArgsConstructor
public class NotifyingSessionRevocationStore implements SessionRevocationStore {

    private final SessionRevocationStore delegate;
    private final SessionRevocationOutbox outbox;
    private final Duration accessTokenLifetime;
    private final TimeProvider timeProvider;

    @Override
    public void revoke(UUID sessionId) {
        delegate.revoke(sessionId);
        enqueue(List.of(sessionId));
    }

    /** 다른 존이 보낸 알림을 받을 때 쓰는 기록이다. 이 앱이 만든 폐기가 아니므로 다시 알리지 않는다. */
    @Override
    public void revokeUntil(UUID sessionId, Instant until) {
        delegate.revokeUntil(sessionId, until);
    }

    @Override
    public List<UUID> revokeAll(UUID userId) {
        List<UUID> revoked = delegate.revokeAll(userId);
        enqueue(revoked);
        return revoked;
    }

    private void enqueue(List<UUID> sessionIds) {
        Instant now = timeProvider.now();
        Instant expiresAt = now.plus(accessTokenLifetime);
        sessionIds.forEach(sessionId -> outbox.enqueue(sessionId, expiresAt, now));
    }
}
