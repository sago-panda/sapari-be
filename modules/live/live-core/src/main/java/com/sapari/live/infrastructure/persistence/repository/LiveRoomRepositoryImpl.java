package com.sapari.live.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

import com.sapari.live.domain.model.LiveRoom;
import com.sapari.live.domain.model.LiveStatus;
import com.sapari.live.domain.model.VodStatus;
import com.sapari.live.domain.repository.AdminRoomFilter;
import com.sapari.live.domain.repository.LiveRoomRepository;
import com.sapari.live.infrastructure.persistence.entity.LiveRoomEntity;
import com.sapari.live.infrastructure.persistence.entity.LiveRoomStatus;
import com.sapari.live.infrastructure.persistence.entity.StreamType;
import com.sapari.live.infrastructure.persistence.mapper.LiveRoomMapper;

@Slf4j
@Repository
@RequiredArgsConstructor
public class LiveRoomRepositoryImpl implements LiveRoomRepository {

    private final LiveRoomJpaRepository liveRoomJpaRepository;
    private final LiveRoomMapper liveRoomMapper;

    @Override
    public LiveRoom save(LiveRoom liveRoom){
        //신규 생성
        if(liveRoom.id() == null){
            LiveRoomEntity entity = liveRoomMapper.toEntity(liveRoom);
            LiveRoomEntity saved = liveRoomJpaRepository.save(entity);

            return liveRoomMapper.toDomain(saved);
        }
        else{
            LiveRoomEntity existingEntity = liveRoomJpaRepository.findById(liveRoom.id())
                    .orElseThrow(() -> new EntityNotFoundException("해당 라이브 방을 찾을 수 없습니다."));

            liveRoomMapper.updateEntityFromDomain(existingEntity, liveRoom);

            return liveRoomMapper.toDomain(liveRoomJpaRepository.save(existingEntity));
        }
    }

    @Override
    public Optional<LiveRoom> findById(UUID id){
        return liveRoomJpaRepository.findById(id)
                .map(liveRoomMapper::toDomain);
    }

    @Override
    public Optional<LiveRoom> findByIdAndSellerId(UUID id, UUID hostId){
        return liveRoomJpaRepository.findByIdAndSellerId(id, hostId)
                .map(liveRoomMapper::toDomain);
    }

    @Override
    public Optional<LiveRoom> findByIdForUpdate(UUID id){
        return liveRoomJpaRepository.findWithLockById(id)
                .map(liveRoomMapper::toDomain);
    }

    @Override
    public Optional<LiveRoom> findByIdAndSellerIdForUpdate(UUID id, UUID hostId){
        return liveRoomJpaRepository.findWithLockByIdAndSellerId(id, hostId)
                .map(liveRoomMapper::toDomain);
    }

    @Override
    public boolean assignRtmpIngressIfAbsent(UUID roomId, UUID sellerId, String ingressId, String rtmpUrl, Instant now){
        return liveRoomJpaRepository.assignRtmpIngressIfAbsent(
                roomId, sellerId, ingressId, rtmpUrl, StreamType.RTMP, LiveRoomStatus.SCHEDULED, now) == 1;
    }

    @Override
    public boolean reassignRtmpIngressIfCurrent(UUID roomId, UUID sellerId, String currentIngressId,
                                                String newIngressId, String rtmpUrl, Instant now){
        return liveRoomJpaRepository.reassignRtmpIngressIfCurrent(roomId, sellerId, currentIngressId,
                newIngressId, rtmpUrl, StreamType.RTMP, LiveRoomStatus.SCHEDULED, now) == 1;
    }

    @Override
    public List<UUID> findStaleLiveRoomIds(Instant threshold, int limit){
        return liveRoomJpaRepository.findByLiveStatusAndStartedAtBeforeOrderByStartedAtAsc(
                        LiveRoomStatus.LIVE, threshold, Limit.of(limit))
                .stream().map(LiveRoomEntity::getId)
                .toList();
    }

    /**
     * 호출자(고아 정리)는 LiveKit 전수 목록에서 id 를 만든다 — 개수를 우리가 정하지 않으므로 장애
     * 복구 직후에는 수천 개가 한 번에 올 수 있다. 회차 예산은 <b>루프</b>를 끊을 뿐 이 쿼리 하나는
     * 못 끊으므로, 바인드 파라미터 수를 여기서 묶는다.
     */
    private static final int ID_CHUNK_SIZE = 500;

    @Override
    public List<LiveRoom> findAllByIds(Set<UUID> ids){
        List<UUID> all = List.copyOf(ids);
        List<LiveRoom> rooms = new ArrayList<>(all.size());
        for (int from = 0; from < all.size(); from += ID_CHUNK_SIZE) {
            rooms.addAll(liveRoomJpaRepository.findAllById(all.subList(from, Math.min(from + ID_CHUNK_SIZE, all.size())))
                    .stream().map(liveRoomMapper::toDomain)
                    .toList());
        }
        return rooms;
    }

    @Override
    public List<UUID> findOverdueScheduledRoomIds(Instant scheduledBefore, int limit){
        return liveRoomJpaRepository.findByLiveStatusAndScheduledAtBeforeOrderByScheduledAtAsc(
                LiveRoomStatus.SCHEDULED, scheduledBefore, Limit.of(limit)
                ).stream().map(LiveRoomEntity::getId)
                .toList();
    }

    @Override
    public List<UUID> findExpiredReadyRoomIds(Instant threshold, int limit){
        return liveRoomJpaRepository.findByLiveStatusAndUpdatedAtBeforeOrderByUpdatedAtAsc(
                LiveRoomStatus.READY, threshold, Limit.of(limit)
                ).stream().map(LiveRoomEntity::getId)
                .toList();
    }

    @Override
    public long countLiveRooms(){
        return liveRoomJpaRepository.countByLiveStatus(LiveRoomStatus.LIVE);
    }

    /**
     * 도메인 상태 종류 ↔ 영속 enum. 포트가 영속 enum 을 노출하지 않게 여기서만 바꾼다.
     * 상태를 추가하면 여기에도 넣어야 한다 — 빠지면 그 상태의 방이 판매자 목록에서 조용히 사라진다
     * ({@code LiveRoomRepositoryImplStatusMapTest} 가 sealed permits 전부를 대조해 막는다).
     */
    static final Map<Class<? extends LiveStatus>, LiveRoomStatus> STATUS_COLUMN = Map.of(
            LiveStatus.Scheduled.class, LiveRoomStatus.SCHEDULED,
            LiveStatus.Ready.class, LiveRoomStatus.READY,
            LiveStatus.Live.class, LiveRoomStatus.LIVE,
            LiveStatus.Suspended.class, LiveRoomStatus.SUSPENDED,
            LiveStatus.Ended.class, LiveRoomStatus.ENDED,
            LiveStatus.Cancelled.class, LiveRoomStatus.CANCELLED);

    @Override
    public List<LiveRoom> findSellerRooms(UUID sellerId, Set<Class<? extends LiveStatus>> statuses,
                                          Instant cursorScheduledAt, UUID cursorId, int limit){
        List<LiveRoomStatus> columns = statuses.stream().map(STATUS_COLUMN::get).toList();
        List<LiveRoomEntity> rows = (cursorScheduledAt == null && cursorId == null)
                ? liveRoomJpaRepository.findSellerRoomsFirstPage(sellerId, columns, Limit.of(limit))
                : liveRoomJpaRepository.findSellerRoomsAfter(sellerId, columns, cursorScheduledAt, cursorId, Limit.of(limit));
        return rows.stream().map(liveRoomMapper::toDomain).toList();
    }

    @Override
    public Map<Class<? extends LiveStatus>, Long> countSellerRoomsByStatus(UUID sellerId){
        Map<LiveRoomStatus, Class<? extends LiveStatus>> byColumn = new EnumMap<>(LiveRoomStatus.class);
        STATUS_COLUMN.forEach((type, column) -> byColumn.put(column, type));
        Map<Class<? extends LiveStatus>, Long> counts = new HashMap<>();
        for (Object[] row : liveRoomJpaRepository.countBySellerGroupByStatus(sellerId)) {
            counts.put(byColumn.get((LiveRoomStatus) row[0]), (Long) row[1]);
        }
        return counts;
    }

    /** 관리자 목록 정렬. id 는 같은 예정 시각의 순서를 고정한다 — 없으면 페이지 경계에서 행이 겹치거나 빠진다. */
    private static final Sort ADMIN_ROOMS_ORDER = Sort.by(Sort.Order.desc("scheduledAt"), Sort.Order.desc("id"));

    @Override
    public List<LiveRoom> findAdminRooms(AdminRoomFilter filter, int page, int size){
        // slice 는 개수 쿼리를 내지 않는다 — 총 개수는 countAdminRooms 가 같은 조건으로 따로 센다.
        // 정렬은 PageRequest 에 싣는다. sortBy(..) 로 주면 정렬 없는 Pageable 이 그것을 덮어 ORDER BY 가 빠진다.
        return liveRoomJpaRepository.findBy(adminRoomSpec(filter),
                        q -> q.slice(PageRequest.of(page, size, ADMIN_ROOMS_ORDER)))
                .stream().map(liveRoomMapper::toDomain).toList();
    }

    @Override
    public long countAdminRooms(AdminRoomFilter filter){
        return liveRoomJpaRepository.count(adminRoomSpec(filter));
    }

    // 걸린 조건만 술어로 만든다 — 고정 JPQL 의 (:p IS NULL OR ...) 는 조건이 빠진 요청에서도 술어가 남아
    // 플래너가 seller_id·scheduled_at 인덱스를 고르기 어렵다.
    private static Specification<LiveRoomEntity> adminRoomSpec(AdminRoomFilter filter){
        List<LiveRoomStatus> columns = filter.statuses().stream().map(STATUS_COLUMN::get).toList();
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(root.get("liveStatus").in(columns));
            if (filter.sellerId() != null) {
                where.add(cb.equal(root.get("sellerId"), filter.sellerId()));
            }
            if (filter.from() != null) {
                where.add(cb.greaterThanOrEqualTo(root.get("scheduledAt"), filter.from()));
            }
            if (filter.to() != null) {
                where.add(cb.lessThan(root.get("scheduledAt"), filter.to()));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    /** 예정 목록에 들어가는 상태 — 포함 조건이다. 제외 목록으로 바꾸면 새 상태가 공개 목록에 새어 나온다. */
    private static final List<LiveRoomStatus> UPCOMING = List.of(LiveRoomStatus.SCHEDULED, LiveRoomStatus.READY);

    @Override
    public List<LiveRoom> findAllLive(int limit){
        return liveRoomJpaRepository.findByLiveStatusOrderByIdAsc(LiveRoomStatus.LIVE, Limit.of(limit))
                .stream().map(liveRoomMapper::toDomain)
                .toList();
    }

    @Override
    public List<LiveRoom> findUpcoming(Instant afterScheduledAt, UUID afterId, int limit){
        List<LiveRoomEntity> rows = afterScheduledAt == null
                ? liveRoomJpaRepository.findUpcoming(UPCOMING, Limit.of(limit))
                : liveRoomJpaRepository.findUpcomingAfter(UPCOMING, afterScheduledAt, afterId, Limit.of(limit));
        return rows.stream().map(liveRoomMapper::toDomain).toList();
    }

    @Override
    public boolean advanceVodStatus(String egressId, VodStatus target, String failedReason){
        Set<VodStatus> predecessors = target.predecessors();
        if (predecessors.isEmpty()) {
            return false;
        }
        List<String> from = predecessors.stream().map(Enum::name).toList();
        return liveRoomJpaRepository.advanceVodStatus(egressId, target.name(), failedReason, from) > 0;
    }

    @Override
    public List<LiveRoom> findReplays(Instant afterEndedAt, UUID afterId, int limit){
        List<LiveRoomEntity> rows = afterEndedAt == null
                ? liveRoomJpaRepository.findReplays(LiveRoomStatus.ENDED, REPLAY_READY, Limit.of(limit))
                : liveRoomJpaRepository.findReplaysAfter(LiveRoomStatus.ENDED, REPLAY_READY, afterEndedAt, afterId,
                        Limit.of(limit));
        return rows.stream().map(liveRoomMapper::toDomain).toList();
    }

    @Override
    public int recoverStuckReplays(Instant endedBefore){
        return liveRoomJpaRepository.recoverStuckReplays(endedBefore);
    }

    @Override
    public List<UUID> findChatCountCandidates(Instant endedBefore, int limit){
        return liveRoomJpaRepository.findChatCountCandidates(endedBefore, limit);
    }

    @Override
    public boolean settleChatCount(UUID roomId, int chatCount, Instant countedAt){
        return liveRoomJpaRepository.settleChatCount(roomId, chatCount, countedAt) == 1;
    }

    private static final com.sapari.live.infrastructure.persistence.entity.VodStatus REPLAY_READY =
            com.sapari.live.infrastructure.persistence.entity.VodStatus.READY;
}
