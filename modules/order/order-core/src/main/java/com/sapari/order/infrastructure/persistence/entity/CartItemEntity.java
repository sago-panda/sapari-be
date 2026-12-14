package com.sapari.order.infrastructure.persistence.entity;

import com.sapari.storage.db.entity.UuidTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * {@code order_schema.cart_items}. 쓰기는 저장소의 upsert·조건부 UPDATE 로만 한다(조회 전용 매핑).
 */
@Getter
@Entity
@Table(schema = "order_schema", name = "cart_items")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CartItemEntity extends UuidTimeEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "option_combination_id")
    private UUID combinationId;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;
}
