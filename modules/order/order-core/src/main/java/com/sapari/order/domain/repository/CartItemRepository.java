package com.sapari.order.domain.repository;

import com.sapari.order.domain.model.CartItem;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 장바구니 라인 영속 포트. 모든 조회·변경은 구매자 id 로 범위를 좁힌다 — 남의 라인은 없는 것과 같다.
 */
public interface CartItemRepository {

    /**
     * 조합을 담는다. 없으면 새 라인, 있으면 기존 수량에 더한다. 결과 수량은 {@code maxQuantity} 를 넘지 않는다.
     * 한 문장 upsert 라 같은 조합을 동시에 담아도 라인이 둘로 생기지 않는다.
     *
     * @return 담은 뒤의 라인
     */
    CartItem addOrMerge(UUID userId, UUID productId, UUID combinationId, int quantity, int maxQuantity, Instant now);

    boolean existsByUserIdAndCombinationId(UUID userId, UUID combinationId);

    long countByUserId(UUID userId);

    /**
     * 구매자의 라인을 최근에 담은 순으로 돌려준다.
     */
    List<CartItem> findByUserId(UUID userId);

    Optional<CartItem> findByIdAndUserId(UUID id, UUID userId);

    /**
     * @return 본인 라인이 있어 바뀌었으면 true
     */
    boolean updateQuantity(UUID id, UUID userId, int quantity, Instant now);

    /**
     * 고른 라인 중 본인 것만 지운다. 없는 id·남의 id 는 무시한다.
     */
    void deleteByIdsAndUserId(Collection<UUID> ids, UUID userId);

    void deleteAllByUserId(UUID userId);
}
