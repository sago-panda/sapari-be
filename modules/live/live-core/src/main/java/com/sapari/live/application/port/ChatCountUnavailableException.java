package com.sapari.live.application.port;

/** {@link LiveChatCounter} 가 채팅 수를 읽지 못했다. 확정 잡이 받아 그 회차를 멈추고, 다음 회차가 다시 센다. */
public class ChatCountUnavailableException extends RuntimeException {

    public ChatCountUnavailableException(Throwable cause) {
        super(cause);
    }
}
