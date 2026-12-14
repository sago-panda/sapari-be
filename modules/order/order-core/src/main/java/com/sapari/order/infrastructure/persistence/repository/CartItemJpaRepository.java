package com.sapari.order.infrastructure.persistence.repository;

import com.sapari.order.infrastructure.persistence.entity.CartItemEntity;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CartItemJpaRepository extends JpaRepository<CartItemEntity, UUID> {

    /**
     * 담기 upsert. 충돌 대상은 V1 의 부분 unique 인덱스 {@code (user_id, product_id, option_combination_id) WHERE option_combination_id IS NOT NULL}
     * 이라 같은 술어를 적어야 PG 가 인덱스를 고른다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO order_schema.cart_items
                   (user_id, product_id, option_combination_id, quantity, created_at, updated_at)
            VALUES (:userId, :productId, :combinationId, LEAST(:quantity, :max), :now, :now)
            ON CONFLICT (user_id, product_id, option_combination_id) WHERE option_combination_id IS NOT NULL
            DO UPDATE SET quantity = LEAST(order_schema.cart_items.quantity + EXCLUDED.quantity, :max),
                          updated_at = EXCLUDED.updated_at
            """, nativeQuery = true)
    int upsert(@Param("userId") UUID userId, @Param("productId") UUID productId,
               @Param("combinationId") UUID combinationId, @Param("quantity") int quantity,
               @Param("max") int max, @Param("now") Instant now);

    Optional<CartItemEntity> findByUserIdAndCombinationId(UUID userId, UUID combinationId);

    boolean existsByUserIdAndCombinationId(UUID userId, UUID combinationId);

    long countByUserId(UUID userId);

    List<CartItemEntity> findByUserIdOrderByCreatedAtDescIdDesc(UUID userId);

    Optional<CartItemEntity> findByIdAndUserId(UUID id, UUID userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE CartItemEntity c SET c.quantity = :quantity, c.updatedAt = :now WHERE c.id = :id AND c.userId = :userId")
    int updateQuantity(@Param("id") UUID id, @Param("userId") UUID userId, @Param("quantity") int quantity,
                       @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM CartItemEntity c WHERE c.id IN :ids AND c.userId = :userId")
    int deleteByIdsAndUserId(@Param("ids") Collection<UUID> ids, @Param("userId") UUID userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM CartItemEntity c WHERE c.userId = :userId")
    int deleteAllByUserId(@Param("userId") UUID userId);
}
