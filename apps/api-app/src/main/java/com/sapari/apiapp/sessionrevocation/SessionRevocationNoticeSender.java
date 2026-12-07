package com.sapari.apiapp.sessionrevocation;

import java.time.Instant;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.sapari.apiapp.sessionrevocation.SessionRevocationOutbox.Entry;
import com.sapari.common.securityjwt.jwt.SessionRevocationNoticeCodec;
import com.sapari.global.time.TimeProvider;

/**
 * 큐의 세션 폐기 알림을 live-app 에 보낸다(SPR-231). 받는 쪽 계약은 SPR-230 의 {@code SessionRevocationWebhookController}.
 *
 * <ul>
 *   <li>2xx — 끝. 2xx 만 성공이다 — POST 는 리다이렉트를 따라가지 않아, 3xx 를 성공으로 보면 알림이 조용히
 *       사라진다.</li>
 *   <li>3xx·429·5xx·연결 실패·시간 초과 — {@code retryDelay} 뒤에 다시. live-app 이 안 받는 동안 한 회차에 여러
 *       건을 시도하면 건마다 시간 초과를 기다리므로, 첫 실패에서 회차를 접는다. 3xx 는 주소 설정 오류라 고치면
 *       {@code exp} 안의 알림은 그때 나간다.</li>
 *   <li>그 밖의 4xx(401·404 등) — 다시 보내도 같으므로 버리고 경고를 남긴다. 두 앱의 설정(주소·키·issuer·access
 *       수명)이 어긋난 것이다.</li>
 *   <li>{@code exp} 가 지난 항목 — 보내지 않고 버린다. 그 세션 토큰은 이미 live-app 에서도 만료됐다.</li>
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
public class SessionRevocationNoticeSender {

    /** 한 회차에 보는 최대 건수. 정상이면 건당 수 ms 라 1초 주기 안에 끝난다. */
    static final int BATCH_SIZE = 50;

    private final SessionRevocationOutbox outbox;
    private final SessionRevocationNoticeCodec codec;
    private final RestClient restClient;
    private final SessionRevocationNoticeProperties properties;
    private final TimeProvider timeProvider;

    @Scheduled(fixedDelay = 1000)
    public void sendDue() {
        for (Entry entry : outbox.due(timeProvider.now(), BATCH_SIZE)) {
            // 만료는 건마다 지금 시각으로 본다 — 앞 건들이 시간 초과로 오래 걸리면 회차 시작 시각은 낡는다.
            if (!outbox.claim(entry) || !entry.expiresAt().isAfter(timeProvider.now())) {
                continue;
            }
            if (!send(entry)) {
                outbox.schedule(entry, timeProvider.now().plus(properties.retryDelay()));
                return;
            }
        }
    }

    /** 보냈거나 다시 보낼 필요가 없으면 true, 다시 보내야 하면 false. */
    private boolean send(Entry entry) {
        try {
            HttpStatusCode status = restClient.post()
                    .contentType(MediaType.TEXT_PLAIN)
                    .body(codec.create(entry.sessionId(), entry.expiresAt()))
                    .retrieve()
                    .toBodilessEntity()
                    .getStatusCode();
            if (!status.is2xxSuccessful()) {
                log.warn("세션 폐기 알림이 도착하지 않음, 재시도 — status={} (주소 설정 확인)", status.value());
                return false;
            }
            return true;
        } catch (RestClientResponseException e) {
            HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
            if (e.getStatusCode().is5xxServerError() || status == HttpStatus.TOO_MANY_REQUESTS) {
                log.warn("세션 폐기 알림 전송 실패, 재시도 — status={}", e.getStatusCode().value());
                return false;
            }
            log.warn("세션 폐기 알림 거부, 버림 — status={} (두 앱의 주소·JWT 키·issuer·access 수명 설정 확인)",
                    e.getStatusCode().value());
            return true;
        } catch (RestClientException e) {
            log.warn("세션 폐기 알림 전송 실패, 재시도 — reason={}", e.getClass().getSimpleName());
            return false;
        }
    }
}
