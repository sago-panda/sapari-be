package com.sapari.live.port;

/**
 * 종료된 방의 채팅 수를 세어 확정한다. 판매자 방송 통계(종료 후 채팅 수)가 읽을 값이다(후속 티켓) — 읽는 쪽은
 * {@code chat_count} 만으로 미확정과 0건을 구분할 수 없으니 {@code chat_counted_at} 도 읽어야 한다.
 * 종료 흐름이 아니라 종료 뒤 따로 도는 잡이 부른다.
 */
public interface SettleChatCountsUseCase {

    /** @return 이번 회차에 확정한 방 수 */
    int settle();
}
