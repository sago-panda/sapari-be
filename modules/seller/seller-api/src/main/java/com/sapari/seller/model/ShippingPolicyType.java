package com.sapari.seller.model;

/**
 * 배송비 정책 유형. DB 컬럼은 {@code seller_shipping_policies.condition_type}.
 */
public enum ShippingPolicyType {
    ALWAYS_FREE,
    FIXED,
    FREE_ABOVE_THRESHOLD
}
