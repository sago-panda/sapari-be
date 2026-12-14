package com.sapari.order.infrastructure.persistence.repository;

import com.sapari.order.domain.model.CartItem;
import com.sapari.order.domain.repository.CartItemRepository;
import com.sapari.order.infrastructure.persistence.mapper.CartItemMapper;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class CartItemRepositoryImpl implements CartItemRepository {

    private final CartItemJpaRepository jpaRepository;
    private final CartItemMapper mapper;

    @Override
    public CartItem addOrMerge(UUID userId, UUID productId, UUID combinationId, int quantity, int maxQuantity,
                               Instant now) {
        jpaRepository.upsert(userId, productId, combinationId, quantity, maxQuantity, now);
        // upsert 가 방금 쓴 행이라 같은 트랜잭션에서 반드시 보인다
        return jpaRepository.findByUserIdAndCombinationId(userId, combinationId)
                .map(mapper::toDomain)
                .orElseThrow();
    }

    @Override
    public boolean existsByUserIdAndCombinationId(UUID userId, UUID combinationId) {
        return jpaRepository.existsByUserIdAndCombinationId(userId, combinationId);
    }

    @Override
    public long countByUserId(UUID userId) {
        return jpaRepository.countByUserId(userId);
    }

    @Override
    public List<CartItem> findByUserId(UUID userId) {
        return jpaRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Optional<CartItem> findByIdAndUserId(UUID id, UUID userId) {
        return jpaRepository.findByIdAndUserId(id, userId).map(mapper::toDomain);
    }

    @Override
    public boolean updateQuantity(UUID id, UUID userId, int quantity, Instant now) {
        return jpaRepository.updateQuantity(id, userId, quantity, now) > 0;
    }

    @Override
    public void deleteByIdsAndUserId(Collection<UUID> ids, UUID userId) {
        if (ids.isEmpty()) {
            return;
        }
        jpaRepository.deleteByIdsAndUserId(ids, userId);
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        jpaRepository.deleteAllByUserId(userId);
    }
}
