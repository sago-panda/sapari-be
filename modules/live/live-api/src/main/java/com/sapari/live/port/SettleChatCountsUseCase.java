package com.sapari.live.port;

/**
 * 종료된 방의 채팅 수를 세어 확정한다. 판매자 방송 통계(종료 후 채팅 수)가 이 값을 읽는다.
 * 종료 흐름이 아니라 종료 뒤 따로 도는 잡이 부른다.
 */
public interface SettleChatCountsUseCase {

    /** @return 이번 회차에 확정한 방 수 */
    int settle();
}
