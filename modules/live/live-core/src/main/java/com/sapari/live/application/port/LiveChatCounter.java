package com.sapari.live.application.port;

import java.util.UUID;

/**
 * 방 하나의 채팅 수. live-core 는 chat-api 에 의존하지 않으므로 live-app 이 chat 포트로 잇는다
 * ({@link LiveViewerCounter} 와 같은 구조). 세는 규칙(공지·삭제 제외, 강퇴자 포함)은 chat 쪽 포트가 정한다.
 */
public interface LiveChatCounter {

    /**
     * 메시지가 없는 방은 0.
     *
     * @throws ChatCountUnavailableException 출처를 읽지 못했다. 0 으로 바꿔 돌려주지 않는다 — 장애가 "채팅 0건" 으로 확정된다.
     */
    long countMessages(UUID roomId);
}
