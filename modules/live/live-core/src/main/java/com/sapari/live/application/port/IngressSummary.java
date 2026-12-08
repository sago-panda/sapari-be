package com.sapari.live.application.port;

import java.time.Instant;

/**
 * @param createdAt 이 앱이 {@code createIngress} 를 부른 시각. 모르면 null — 이 규칙 전에 만든 ingress 나
 *                  다른 경로로 만든 ingress 다. 고아 정리의 유예를 이 ingress 자기 나이로 재는 데 쓴다.
 */
public record IngressSummary(
        String ingressId,
        String roomName,
        boolean publishing,
        Instant createdAt
) {

    /** 생성 시각을 모르는 ingress. */
    public IngressSummary(String ingressId, String roomName, boolean publishing) {
        this(ingressId, roomName, publishing, null);
    }
}
