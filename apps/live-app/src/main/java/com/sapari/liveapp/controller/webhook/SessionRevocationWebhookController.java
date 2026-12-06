package com.sapari.liveapp.controller.webhook;

import io.jsonwebtoken.JwtException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletRequest;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.sapari.common.securityjwt.jwt.SessionRevocationNotice;
import com.sapari.common.securityjwt.jwt.SessionRevocationNoticeCodec;
import com.sapari.common.securityjwt.store.SessionRevocationStore;

/**
 * api-app 이 보내는 세션 폐기 알림을 받는다(SPR-230). 홈랩과 이 앱은 Redis 를 공유하지 않아, 알림이 없으면 홈랩에서
 * 로그아웃한 토큰을 이 앱이 만료 때까지 받아 준다.
 *
 * <p>인증은 Spring Security 가 아니라 <b>본문 서명</b>({@link SessionRevocationNoticeCodec})이다. 그래서
 * {@code permitAll} 로 열고, {@code /webhooks/} 아래에 두어 본문 크기 상한·레이트리밋 필터를 LiveKit webhook 과
 * 함께 받는다.
 *
 * <p>기록은 기존 폐기 키에 {@link SessionRevocationStore#revokeUntil} 로 한다. 알림의 {@code exp} 는 발신 쪽
 * 시계 기준이라, 그 시계가 앞서 있으면 access 수명보다 멀 수 있다(코덱이 시계 여유만큼 받아 준다). 키를 access
 * 수명만 두면 그 차이만큼 먼저 풀려 마지막 토큰이 다시 통과하므로, {@code exp} 까지 남긴다. 키가 같아
 * {@code TokenRevocationFilter} 는 바뀐 것 없이 그 세션을 폐기로 읽는다.
 *
 * <p>LiveKit webhook 과 반대로, 저장소가 실패하면 그대로 던져 5xx 가 된다 — 발신 쪽이 재시도한다. 서명이 틀린
 * 요청은 401 이고 재시도해도 결과가 같다.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/webhooks/session-revocations")
public class SessionRevocationWebhookController {

    /** 알림 한 장은 1KB 남짓이다. 넉넉히 잡아도 LiveKit webhook(64KB)보다 훨씬 작다. */
    static final int MAX_BODY_BYTES = 4 * 1024;

    private final SessionRevocationNoticeCodec codec;
    private final SessionRevocationStore sessionRevocationStore;

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void receive(HttpServletRequest request) throws IOException {
        // 상한 + 1 바이트까지만 읽는다. Content-Length 가 없는(chunked) 요청도 힙에 다 올리지 않는다.
        byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        }

        SessionRevocationNotice notice;
        try {
            notice = codec.parse(new String(body, StandardCharsets.US_ASCII).trim());
        } catch (JwtException | IllegalArgumentException e) {
            // 미인증 경로라 사유는 로그에만 남긴다(클래스 이름만 — 메시지에 입력이 섞일 수 있다).
            log.warn("세션 폐기 알림 거부 — reason={}", e.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }

        sessionRevocationStore.revokeUntil(notice.sessionId(), notice.expiresAt());
    }
}
