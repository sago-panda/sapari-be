package com.sapari.customer.infrastructure.persistence.entity;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import com.sapari.storage.db.entity.UuidTimeEntity;

/** 수령인·연락처·주소 컬럼은 암호문을 담는다 — 암·복호화는 {@code CustomerAddressMapper} 가 한다. */
@Entity
@Getter
@Table(name = "user_addresses", schema = "customer_schema")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CustomerAddressEntity extends UuidTimeEntity {

    @Column(nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, length = 50)
    private String alias;

    @Column(nullable = false, columnDefinition = "text")
    private String recipientName;

    @Column(nullable = false, columnDefinition = "text")
    private String phone;

    @Column(nullable = false, columnDefinition = "text")
    private String address;

    @Column(columnDefinition = "text")
    private String addressDetail;

    @Column(nullable = false, length = 10)
    private String postalCode;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault;

    public static CustomerAddressEntity of(UUID userId, String alias, String recipientName, String phone,
                                           String address, String addressDetail, String postalCode,
                                           boolean isDefault) {
        CustomerAddressEntity entity = new CustomerAddressEntity();
        entity.userId = userId;
        entity.apply(alias, recipientName, phone, address, addressDetail, postalCode, isDefault);
        return entity;
    }

    public void apply(String alias, String recipientName, String phone, String address, String addressDetail,
                      String postalCode, boolean isDefault) {
        this.alias = alias;
        this.recipientName = recipientName;
        this.phone = phone;
        this.address = address;
        this.addressDetail = addressDetail;
        this.postalCode = postalCode;
        this.isDefault = isDefault;
    }
}
