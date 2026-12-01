package com.sapari.live.application.service;

import lombok.RequiredArgsConstructor;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sapari.live.domain.repository.LiveRoomRepository;

/**
 * 방 하나의 채팅 수 확정 쓰기의 트랜잭션 경계. {@link SettleChatCountsService} 가 방마다 부른다 — 그 회차 전체를
 * 트랜잭션으로 묶지 않으려고 따로 둔다. 경계를 application 에 두는 것은 {@code @Transactional} 배치 규칙(ArchUnit)이다.
 */
@Service
@RequiredArgsConstructor
public class ChatCountWriter {

    private final LiveRoomRepository liveRoomRepository;

    /** @return 썼으면 true. false 면 다른 인스턴스가 먼저 확정했다. */
    @Transactional
    public boolean settle(UUID roomId, int chatCount, Instant countedAt) {
        return liveRoomRepository.settleChatCount(roomId, chatCount, countedAt);
    }
}
