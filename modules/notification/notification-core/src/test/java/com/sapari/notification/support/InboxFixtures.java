package com.sapari.notification.support;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 알림함 테스트 데이터. 행을 쓰는 발송 파이프라인은 다음 티켓이라 여기서는 행을 직접 넣는다.
 *
 * <p>마이그레이션은 이번 달부터 파티션을 만든다. 테스트는 "N개월 전" 행이 필요해서 지난 12개월 파티션을 여기서
 * 만든다(운영에는 없는 과거 달이다 — 운영 DB 에서는 그 달이 이번 달일 때 만들어진다).
 */
public final class InboxFixtures {

    private final JdbcTemplate jdbc;

    public InboxFixtures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 마케팅 브로드캐스트는 동의한 사용자 전원이 보는 행이라 테스트끼리 섞인다(컨테이너를 JVM 안에서 공유한다).
     * 마케팅을 쓰는 테스트 클래스는 테스트마다 먼저 비운다.
     */
    public void clearMarketingBroadcasts() {
        jdbc.update("DELETE FROM notification_schema.notification_broadcasts WHERE audience_kind = 'ALL_MARKETING'");
    }

    public void createPastPartitions() {
        YearMonth thisMonth = YearMonth.now(ZoneOffset.UTC);
        for (int i = 1; i <= 12; i++) {
            YearMonth month = thisMonth.minusMonths(i);
            for (String parent : new String[]{"notifications", "notification_broadcasts"}) {
                jdbc.execute("""
                        CREATE TABLE IF NOT EXISTS notification_schema.%s_%04d%02d
                        PARTITION OF notification_schema.%s FOR VALUES FROM ('%s') TO ('%s')
                        """.formatted(parent, month.getYear(), month.getMonthValue(), parent,
                        month.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant(),
                        month.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant()));
            }
        }
    }

    /** 개인 알림 한 행. inserted_at 은 created_at 과 같게 둔다(파이프라인 지연 0). */
    public UUID personal(UUID userId, Instant createdAt, boolean read) {
        return personal(userId, createdAt, createdAt, read);
    }

    public UUID personal(UUID userId, Instant createdAt, Instant insertedAt, boolean read) {
        return personal(UUID.randomUUID(), userId, createdAt, insertedAt, read);
    }

    public UUID personal(UUID id, UUID userId, Instant createdAt, Instant insertedAt, boolean read) {
        jdbc.update("""
                INSERT INTO notification_schema.notifications
                    (id, user_id, source_event_id, type, title, message, is_read, created_at, inserted_at)
                VALUES (?, ?, ?, 'ORDER_PAID', 't', 'm', ?, ?, ?)
                """, id, userId, UUID.randomUUID(), read, Timestamp.from(createdAt), Timestamp.from(insertedAt));
        return id;
    }

    /** 라이브 방 브로드캐스트. audience_until 은 계획 마감(그 방송에 푸시를 받을 수 있는 마지막 시각). */
    public UUID liveBroadcast(UUID roomId, Instant createdAt, Instant audienceUntil) {
        return liveBroadcast(roomId, createdAt, audienceUntil, null);
    }

    public UUID liveBroadcast(UUID roomId, Instant createdAt, Instant audienceUntil, Instant revokedAt) {
        return liveBroadcast(UUID.randomUUID(), roomId, createdAt, audienceUntil, revokedAt);
    }

    public UUID liveBroadcast(UUID id, UUID roomId, Instant createdAt, Instant audienceUntil, Instant revokedAt) {
        jdbc.update("""
                INSERT INTO notification_schema.notification_broadcasts
                    (id, source_event_id, type, audience_kind, audience_ref, title, message, created_at, inserted_at,
                     audience_until, revoked_at)
                VALUES (?, ?, 'LIVE_STARTED', 'LIVE_ROOM', ?, 't', 'm', ?, ?, ?, ?)
                """, id, UUID.randomUUID(), roomId, Timestamp.from(createdAt), Timestamp.from(createdAt),
                Timestamp.from(audienceUntil), revokedAt == null ? null : Timestamp.from(revokedAt));
        return id;
    }

    public void subscribe(UUID userId, UUID roomId, Instant subscribedAt, Instant unsubscribedAt) {
        jdbc.update("""
                INSERT INTO notification_schema.live_audiences (room_id, user_id, subscribed_at, unsubscribed_at, version)
                VALUES (?, ?, ?, ?, 1)
                """, roomId, userId, Timestamp.from(subscribedAt),
                unsubscribedAt == null ? null : Timestamp.from(unsubscribedAt));
    }

    /** 전체 마케팅 브로드캐스트. 누가 보는지는 notification_settings 의 동의 상태가 정한다. */
    public UUID marketingBroadcast(Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO notification_schema.notification_broadcasts
                    (id, source_event_id, type, audience_kind, title, message, created_at, inserted_at)
                VALUES (?, ?, 'MARKETING', 'ALL_MARKETING', 't', 'm', ?, ?)
                """, id, UUID.randomUUID(), Timestamp.from(createdAt), Timestamp.from(createdAt));
        return id;
    }

    public void marketingConsent(UUID userId, boolean enabled, Instant consentedAt) {
        jdbc.update("""
                INSERT INTO notification_schema.notification_settings
                    (user_id, restock_enabled, coupon_expiry_enabled, grade_change_enabled, marketing_enabled,
                     marketing_consented_at, created_at, updated_at)
                VALUES (?, true, true, true, ?, ?, now(), now())
                """, userId, enabled, consentedAt == null ? null : Timestamp.from(consentedAt));
    }

    public void readMarks(UUID userId, Instant personalReadThrough, Instant broadcastsReadThrough) {
        jdbc.update("""
                INSERT INTO notification_schema.inbox_read_marks (user_id, personal_read_through, broadcasts_read_through)
                VALUES (?, ?, ?)
                """, userId, personalReadThrough == null ? null : Timestamp.from(personalReadThrough),
                broadcastsReadThrough == null ? null : Timestamp.from(broadcastsReadThrough));
    }

    public void broadcastRead(UUID userId, UUID broadcastId) {
        jdbc.update("INSERT INTO notification_schema.broadcast_reads (user_id, broadcast_id) VALUES (?, ?)",
                userId, broadcastId);
    }
}
