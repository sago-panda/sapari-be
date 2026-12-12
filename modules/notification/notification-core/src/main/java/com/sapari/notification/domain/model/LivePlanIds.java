package com.sapari.notification.domain.model;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.UUID;

/**
 * 라이브 SOON·START 계획의 id. 봉투 eventId 는 T-10 에 아직 없어서 (종류, roomId, scheduledAt) 으로 결정한다 —
 * 겹친 스케줄러·재배달이 같은 행을 가리키게. scheduledAt 은 epoch millis 10진 문자열로 고정한다(표기가 다르면
 * id 가 둘이 된다). SOON 브로드캐스트의 source_event_id 도 SOON 계획 id 와 같은 값이다.
 */
public final class LivePlanIds {

    /** notification 라이브 계획의 UUIDv5 네임스페이스. 바꾸면 이미 만든 계획을 찾지 못한다. */
    static final UUID NAMESPACE = UUID.fromString("6f0a3c52-8d1e-4b7a-9c2f-5e4d3b2a1908");

    private LivePlanIds() {
    }

    public static UUID soon(UUID roomId, Instant scheduledAt) {
        return v5("LIVE_STARTING_SOON:" + roomId + ":" + scheduledAt.toEpochMilli());
    }

    public static UUID start(UUID roomId, Instant scheduledAt) {
        return v5("LIVE_STARTING:" + roomId + ":" + scheduledAt.toEpochMilli());
    }

    /** RFC 9562 UUIDv5: SHA-1(네임스페이스 16바이트 ‖ 이름) 앞 16바이트에 버전·변형 비트를 덮는다. */
    static UUID v5(String name) {
        MessageDigest sha1;
        try {
            sha1 = MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 이 없는 JVM", e);
        }
        ByteBuffer ns = ByteBuffer.allocate(16);
        ns.putLong(NAMESPACE.getMostSignificantBits()).putLong(NAMESPACE.getLeastSignificantBits());
        sha1.update(ns.array());
        byte[] hash = sha1.digest(name.getBytes(StandardCharsets.UTF_8));
        hash[6] = (byte) ((hash[6] & 0x0f) | 0x50);
        hash[8] = (byte) ((hash[8] & 0x3f) | 0x80);
        ByteBuffer bytes = ByteBuffer.wrap(hash, 0, 16);
        return new UUID(bytes.getLong(), bytes.getLong());
    }
}
