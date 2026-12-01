package com.sapari.live.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.sapari.global.time.TimeProvider;
import com.sapari.live.application.port.ChatCountUnavailableException;
import com.sapari.live.application.port.LiveChatCounter;
import com.sapari.live.domain.repository.LiveRoomRepository;
import com.sapari.live.port.SettleChatCountsUseCase;

/**
 * 종료 {@link #DELAY} 가 지난 방의 채팅 수를 세어 {@code chat_count} 에 확정한다.
 *
 * <p>종료 트랜잭션에서 세지 않는 이유: 채팅 저장소 호출이 트랜잭션 안에 들어가고, chat 이 종료 신호를 받아 세션을
 * 닫기 전에 들어온 마지막 메시지가 빠진다. {@link #DELAY} 는 그 틈을 덮는다.
 *
 * <p>트랜잭션을 두르지 않는다 — 방마다 채팅 저장소를 부르는 동안 DB 연결을 잡지 않으려고, 쓰기는 방마다
 * {@link ChatCountWriter} 의 한 문장(조건부 UPDATE)으로 끝낸다. 그래서 회차가 중간에 멈춰도 앞서 확정한 방은 남는다.
 *
 * <p>채팅 저장소를 읽지 못하면 그 회차를 멈추고 던진다. 나머지 방도 같은 저장소를 읽으므로 계속해도 같은 실패만 반복한다.
 * 0 으로 확정하지 않는다 — 다음 회차가 그 방부터 다시 센다.
 *
 * <p>감수한 한계: 확정 뒤에 지운 메시지는 반영되지 않는다(삭제는 방 상태를 보지 않는다). 값은 확정 시점의 수다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SettleChatCountsService implements SettleChatCountsUseCase {

    static final Duration DELAY = Duration.ofMinutes(1);
    static final int BATCH_SIZE = 100;

    private final LiveRoomRepository liveRoomRepository;
    private final ChatCountWriter chatCountWriter;
    private final LiveChatCounter liveChatCounter;
    private final TimeProvider timeProvider;

    @Override
    public int settle() {
        Instant now = timeProvider.now();
        List<UUID> candidates = liveRoomRepository.findChatCountCandidates(now.minus(DELAY), BATCH_SIZE);
        int settled = 0;
        for (UUID roomId : candidates) {
            long count;
            try {
                count = liveChatCounter.countMessages(roomId);
            } catch (ChatCountUnavailableException e) {
                log.warn("채팅 수 확정 중단 — 채팅 저장소를 읽지 못함. roomId={}, 이번 회차 확정 {}건", roomId, settled);
                throw e;
            }
            if (chatCountWriter.settle(roomId, toColumn(count), now)) {
                settled++;
            }
        }
        return settled;
    }

    /** 포트는 long, 컬럼은 integer — 넘치면 상한으로 자른다. 던지면 그 방이 맨 앞에 남아 매 회차를 막는다. */
    static int toColumn(long count) {
        return (int) Math.min(count, Integer.MAX_VALUE);
    }
}
