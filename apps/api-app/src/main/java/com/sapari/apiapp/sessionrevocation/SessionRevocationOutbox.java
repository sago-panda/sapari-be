package com.sapari.apiapp.sessionrevocation;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * live-app 에 보낼 세션 폐기 알림 큐. 이 앱(홈랩) Redis 의 sorted set 하나이고, 점수는 다음에 보낼 시각(ms)이다.
 *
 * <p>여러 인스턴스가 같은 큐를 돈다. 꺼낸 항목은 {@link #claim} 의 {@code ZREM} 이 1 을 돌려준 인스턴스 하나만
 * 보낸다.
 *
 * <p>받아들인 것(알림은 최선 노력이고, 놓치면 그 세션이 live-app 에서 최대 access 수명까지 통과한다):
 * <ul>
 *   <li>유실 — 폐기 기록과 큐 넣기 사이, 또는 꺼낸 뒤 보내기 전에 인스턴스가 죽을 때. 큐와 폐기 키가 같은
 *       Redis 라 대개 함께 실패한다.</li>
 *   <li>재시도 대기 건너뛰기 — 한 인스턴스가 실패해 다시 넣은 직후 다른 인스턴스가 옛 목록으로 꺼내면 바로 한 번 더
 *       보낸다. 받는 쪽이 멱등이라 결과는 같다.</li>
 *   <li>이 Redis 에 쓸 수 있으면 임의 세션을 live-app 에서 끊을 수 있다. 그 권한이면 이미 이 앱의 토큰 저장소를
 *       다루므로 새 권한은 아니다. 기간은 받는 쪽의 exp 상한이 막는다.</li>
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
public class SessionRevocationOutbox {

    static final String KEY = "session-revocation:outbox";

    private final StringRedisTemplate redisTemplate;

    /** {@code sessionId} 폐기 알림을 지금 보낼 항목으로 넣는다. 같은 항목(세션·exp)이 이미 있으면 보낼 시각만 지금으로 바뀐다. */
    public void enqueue(UUID sessionId, Instant expiresAt, Instant now) {
        schedule(new Entry(sessionId, expiresAt), now);
    }

    /**
     * 보낼 시각이 된 항목을 최대 {@code limit} 개 본다. 꺼내지는 않는다 — {@link #claim} 으로 꺼낸다.
     * 형식이 깨진 항목은 지운다. 남겨 두면 매 회차 맨 앞에 걸려 뒤 알림이 모두 멈춘다.
     */
    public List<Entry> due(Instant now, int limit) {
        Set<String> members = redisTemplate.opsForZSet()
                .rangeByScore(KEY, Double.NEGATIVE_INFINITY, now.toEpochMilli(), 0, limit);
        if (members == null) {
            return List.of();
        }
        List<Entry> entries = new ArrayList<>(members.size());
        for (String member : members) {
            try {
                entries.add(Entry.parse(member));
            } catch (IllegalArgumentException e) {
                redisTemplate.opsForZSet().remove(KEY, member);
                log.warn("세션 폐기 알림 큐에서 형식이 깨진 항목을 지움 — reason={}", e.getClass().getSimpleName());
            }
        }
        return entries;
    }

    /** 항목을 꺼낸다. 다른 인스턴스가 먼저 꺼냈으면 false 다. */
    public boolean claim(Entry entry) {
        Long removed = redisTemplate.opsForZSet().remove(KEY, entry.member());
        return removed != null && removed > 0;
    }

    /** 항목을 {@code at} 에 다시 보내도록 넣는다. */
    public void schedule(Entry entry, Instant at) {
        redisTemplate.opsForZSet().add(KEY, entry.member(), at.toEpochMilli());
    }

    /** 큐 항목. 서명은 보낼 때 한다 — 큐에는 비밀이 아닌 값만 둔다. */
    public record Entry(UUID sessionId, Instant expiresAt) {

        String member() {
            return sessionId + "|" + expiresAt.getEpochSecond();
        }

        /** 형식이 틀리면 {@link IllegalArgumentException}. */
        static Entry parse(String member) {
            int bar = member.indexOf('|');
            if (bar < 0) {
                throw new IllegalArgumentException("구분자가 없습니다.");
            }
            return new Entry(UUID.fromString(member.substring(0, bar)),
                    Instant.ofEpochSecond(Long.parseLong(member.substring(bar + 1))));
        }
    }
}
