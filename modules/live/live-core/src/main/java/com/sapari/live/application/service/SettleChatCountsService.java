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
 * 닫기 전에 들어온 마지막 메시지가 빠진다. {@link #DELAY} 는 그 틈을 덮는다 — 종료 키·이벤트는 커밋 뒤
 * {@link PostCommitMediaCleanup} 의 LiveKit 호출(호출마다 {@code LiveKitConfig} 의 callTimeout, 순차)이 끝난 다음에
 * 나가고, 그 신호를 놓친 chat 세션은 {@code ChatSessionRegistry.ROOM_ALIVE_RECHECK_INTERVAL_NANOS} 간격으로만 종료를
 * 다시 확인한다. 둘 중 하나를 늘리면 이 값도 다시 볼 것.
 *
 * <p>트랜잭션을 두르지 않는다 — 방마다 채팅 저장소를 부르는 동안 DB 연결을 잡지 않으려고, 쓰기는 방마다
 * {@link ChatCountWriter} 의 한 문장(조건부 UPDATE)으로 끝낸다. 그래서 회차가 중간에 멈춰도 앞서 확정한 방은 남는다.
 *
 * <p>채팅 저장소를 읽지 못한 방은 0 으로 확정하지 않고 건너뛴다 — 다음 회차가 다시 센다. 건너뛰는 이유: 후보 순서가
 * 고정이라, 그 방에서 회차를 멈추면 그 방만의 실패(큰 방의 연산 시간 초과 등)가 뒤의 모든 방을 막는다.
 * {@link #MAX_CONSECUTIVE_FAILURES} 번 연달아 실패하면 저장소 장애로 보고 회차를 멈춘다 — 계속 돌면 회차 하나가
 * 방 수 × 연산 상한만큼 늘어진다.
 *
 * <p>감수한 한계 — 값은 확정 시점의 수다:
 * <ul>
 *   <li>확정 뒤에 지운 메시지는 반영되지 않는다(삭제는 방 상태를 보지 않는다).</li>
 *   <li>종료 신호가 {@link #DELAY} 보다 늦거나 둘 다 유실되면(at-most-once) 그 뒤에 받은 메시지가 빠진다.</li>
 *   <li>채팅 저장소가 오류 없이 0 을 돌려주는 설정 오류(다른 DB 를 가리킴)도 그대로 확정된다. 되돌리는 법은
 *       {@code .claude/rules/live/persistence.md}.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SettleChatCountsService implements SettleChatCountsUseCase {

    static final Duration DELAY = Duration.ofMinutes(5);
    static final int BATCH_SIZE = 100;
    static final int MAX_CONSECUTIVE_FAILURES = 3;

    private final LiveRoomRepository liveRoomRepository;
    private final ChatCountWriter chatCountWriter;
    private final LiveChatCounter liveChatCounter;
    private final TimeProvider timeProvider;

    @Override
    public int settle() {
        Instant now = timeProvider.now();
        List<UUID> candidates = liveRoomRepository.findChatCountCandidates(now.minus(DELAY), BATCH_SIZE);
        int settled = 0;
        int consecutiveFailures = 0;
        for (UUID roomId : candidates) {
            long count;
            try {
                count = liveChatCounter.countMessages(roomId);
            } catch (ChatCountUnavailableException e) {
                if (++consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                    log.warn("채팅 수 확정 중단 — {}번 연달아 채팅 저장소를 읽지 못함. 이번 회차 확정 {}건",
                            consecutiveFailures, settled);
                    throw e;
                }
                log.warn("채팅 수 확정 건너뜀 — 채팅 저장소를 읽지 못함. roomId={}", roomId, e);
                continue;
            }
            consecutiveFailures = 0;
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
