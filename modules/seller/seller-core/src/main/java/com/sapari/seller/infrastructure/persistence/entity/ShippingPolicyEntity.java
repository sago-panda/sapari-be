package com.sapari.seller.infrastructure.persistence.entity;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.sapari.seller.model.ShippingPolicyType;
import com.sapari.storage.db.entity.UuidTimeEntity;

@Entity
@Getter
@Table(name = "seller_shipping_policies", schema = "seller_schema")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ShippingPolicyEntity extends UuidTimeEntity {

    @Column(nullable = false)
    private UUID sellerId;

    @Column(nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 25)
    private ShippingPolicyType conditionType;

    @Column(nullable = false)
    private int baseFee;

    private Integer freeThreshold;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "is_default", nullable = false)
    private boolean defaultPolicy;

    public static ShippingPolicyEntity of(
            UUID sellerId,
            String name,
            ShippingPolicyType conditionType,
            int baseFee,
            Integer freeThreshold,
            boolean active,
            boolean defaultPolicy
    ) {
        ShippingPolicyEntity entity = new ShippingPolicyEntity();

        entity.sellerId = sellerId;
        entity.name = name;
        entity.conditionType = conditionType;
        entity.baseFee = baseFee;
        entity.freeThreshold = freeThreshold;
        entity.active = active;
        entity.defaultPolicy = defaultPolicy;

        return entity;
    }

    public void clearDefault() {
        this.defaultPolicy = false;
    }
}
