package com.sapari.seller.command;

import java.util.UUID;

import com.sapari.seller.model.ShippingPolicyType;

/**
 * @param fixedFee      배송비, ALWAYS_FREE면 null 가능
 * @param freeThreshold 무료 기준 금액, FREE_ABOVE_THRESHOLD일 때만
 * @param isDefault     기본 정책으로 지정할지. 판매자의 첫 정책은 이 값과 관계없이 기본이 된다
 */
public record CreateShippingPolicyCommand(
        UUID sellerId,
        String name,
        ShippingPolicyType policyType,
        Integer fixedFee,
        Integer freeThreshold,
        boolean isDefault
) {
}
