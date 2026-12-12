package com.sapari.notification.support;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/** 팬아웃 계획 테스트 데이터와 확인용 조회. */
public final class FanoutFixtures {

    public static final UUID MIN_UUID = new UUID(0L, 0L);

    private final JdbcTemplate jdbc;

    public FanoutFixtures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 사용자 id 를 정렬 순서대로 만든다 — 묶음 경계를 눈으로 확인하려고. */
    public static UUID user(UUID roomId, int n) {
        return new UUID(roomId.getMostSignificantBits(), n);
    }

    public void subscribe(UUID roomId, UUID userId, Instant unsubscribedAt) {
        jdbc.update("""
                INSERT INTO notification_schema.live_audiences (room_id, user_id, subscribed_at, unsubscribed_at, version)
                VALUES (?, ?, now() - interval '1 day', ?, 1)
                """, roomId, userId, unsubscribedAt == null ? null : Timestamp.from(unsubscribedAt));
    }

    public record Batch(int batchNo, UUID from, UUID to, String status, int attempt) {
    }

    public List<Batch> batches(UUID planId) {
        return jdbc.query("""
                SELECT batch_no, from_user_id, to_user_id, status, attempt FROM notification_schema.fanout_batches
                WHERE plan_id = ? ORDER BY batch_no
                """, (rs, i) -> new Batch(rs.getInt(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                rs.getString(4), rs.getInt(5)), planId);
    }

    public record Plan(String status, Integer nextBatchNo, Instant deadline, String lane, String type) {
    }

    public Plan plan(UUID planId) {
        List<Plan> plans = jdbc.query("""
                SELECT status, next_batch_no, deadline, lane, type FROM notification_schema.fanout_plans WHERE plan_id = ?
                """, (rs, i) -> new Plan(rs.getString(1), (Integer) rs.getObject(2),
                rs.getTimestamp(3).toInstant(), rs.getString(4), rs.getString(5)), planId);
        return plans.isEmpty() ? null : plans.getFirst();
    }

    public record Broadcast(UUID id, String type, UUID audienceRef, Instant createdAt, Instant audienceUntil,
                            Instant revokedAt) {
    }

    public List<Broadcast> broadcasts(UUID sourceEventId) {
        return jdbc.query("""
                SELECT id, type, audience_ref, created_at, audience_until, revoked_at
                FROM notification_schema.notification_broadcasts WHERE source_event_id = ?
                """, (rs, i) -> new Broadcast(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                rs.getTimestamp(4).toInstant(), rs.getTimestamp(5).toInstant(),
                rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant()), sourceEventId);
    }
}
