package com.sapari.common.securityjwt.jwt;

import java.time.Instant;
import java.util.UUID;

/**
 * 검증을 마친 세션 폐기 알림({@link SessionRevocationNoticeCodec}).
 *
 * @param sessionId 폐기할 로그인 세션(sid)
 * @param expiresAt 그 세션의 access 토큰이 모두 만료되는 시각
 */
public record SessionRevocationNotice(UUID sessionId, Instant expiresAt) {
}
