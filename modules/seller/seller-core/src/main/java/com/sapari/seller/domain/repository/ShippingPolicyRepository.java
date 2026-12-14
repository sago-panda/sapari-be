package com.sapari.seller.domain.repository;

import java.util.List;
import java.util.UUID;

import com.sapari.seller.domain.model.ShippingPolicy;

public interface ShippingPolicyRepository {

    ShippingPolicy save(ShippingPolicy shippingPolicy);

    boolean existsBySellerId(UUID sellerId);

    /** 판매자의 기본 정책 지정을 해제한다. 새 기본 정책을 저장하기 전에 부른다. */
    void clearDefault(UUID sellerId);

    /** 기본 정책이 먼저, 나머지는 만든 순서. */
    List<ShippingPolicy> findAllBySellerId(UUID sellerId);
}
