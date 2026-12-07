package com.sapari.apiapp.sessionrevocation;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * live-app 에 세션 폐기를 알리는 설정(SPR-231). {@code url} 이 비어 있으면(로컬·홈랩 단독) 알림 전체가 꺼진다 —
 * {@link SessionRevocationNoticeConfig}.
 *
 * @param url            live-app 의 {@code POST /webhooks/session-revocations} 전체 주소. https 만(로컬은 http://localhost)
 * @param connectTimeout 연결 상한. 기본 1초
 * @param readTimeout    응답 상한. 기본 2초
 * @param retryDelay     실패한 알림을 다시 보내기까지 기다리는 시간. 기본 5초
 */
@ConfigurationProperties("sapari.session-revocation-notice")
public record SessionRevocationNoticeProperties(
        URI url,
        Duration connectTimeout,
        Duration readTimeout,
        Duration retryDelay
) {

    public SessionRevocationNoticeProperties {
        if (url != null && !url.toString().isBlank()) {
            requireUsableUrl(url);
        }
        connectTimeout = positiveOr(connectTimeout, Duration.ofSeconds(1));
        readTimeout = positiveOr(readTimeout, Duration.ofSeconds(2));
        retryDelay = positiveOr(retryDelay, Duration.ofSeconds(5));
    }

    /**
     * https 절대 URL 만 받는다. 홈랩→클라우드는 공용 인터넷이라, 평문이면 중간자가 알림을 버리거나 막을 수 있다.
     * 로컬 시험용으로 loopback 만 http 를 허용한다.
     */
    private static void requireUsableUrl(URI url) {
        if (url.isOpaque() || url.getHost() == null) {
            throw new IllegalArgumentException("sapari.session-revocation-notice.url 은 host 가 있는 절대 URL 이어야 합니다.");
        }
        boolean loopback = switch (url.getHost()) {
            case "localhost", "127.0.0.1", "[::1]" -> true;
            default -> false;
        };
        if (!("https".equals(url.getScheme()) || ("http".equals(url.getScheme()) && loopback))) {
            throw new IllegalArgumentException(
                    "sapari.session-revocation-notice.url 은 https 여야 합니다(http 는 localhost 만).");
        }
    }

    private static Duration positiveOr(Duration value, Duration fallback) {
        return value == null || value.isZero() || value.isNegative() ? fallback : value;
    }
}
