package com.sapari.common.securityjwt.store;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface SessionRevocationStore {

    /**
     * 로그인 세션을 폐기 상태로 등록한다.
     */
    void revoke(UUID sessionId);

    /**
     * 로그인 세션을 적어도 {@code until} 까지 폐기 상태로 둔다. 다른 존의 발급자가 보낸 알림처럼, 상대 시계로 잰
     * 만료가 이 앱 기준 access 수명보다 늦을 수 있을 때 쓴다 — {@link #revoke} 만으로는 그 차이만큼 먼저 풀린다.
     */
    void revokeUntil(UUID sessionId, Instant until);

    /**
     * 사용자의 모든 로그인 세션을 폐기 상태로 등록하고, 폐기한 세션 id 를 돌려준다 — 다른 존에 알릴 때 쓴다.
     */
    List<UUID> revokeAll(UUID userId);
}
