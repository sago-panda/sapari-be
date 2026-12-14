package com.sapari.seller.domain.model;

import java.util.UUID;

import com.sapari.seller.domain.exception.SellerErrorCode;
import com.sapari.seller.domain.exception.SellerException;
import com.sapari.seller.model.ShippingPolicyType;

/**
 * 판매자 배송비 정책. 판매자당 기본 정책({@code isDefault})은 하나다.
 *
 * <p>금액 조합은 유형이 정한다. 맞지 않으면 고쳐 저장하지 않고 거절한다.
 * <ul>
 *   <li>ALWAYS_FREE — 배송비 0(비워 보내면 0), 무료 기준 금액 없음</li>
 *   <li>FIXED — 배송비 &gt; 0, 무료 기준 금액 없음</li>
 *   <li>FREE_ABOVE_THRESHOLD — 배송비 &gt; 0, 무료 기준 금액 &gt; 0</li>
 * </ul>
 */
public record ShippingPolicy(
        UUID shippingPolicyId,
        UUID sellerId,
        String name,
        ShippingPolicyType policyType,
        int fixedFee,
        Integer freeThreshold,
        boolean active,
        boolean isDefault
) {

    public static ShippingPolicy create(
            UUID sellerId,
            String name,
            ShippingPolicyType policyType,
            Integer fixedFee,
            Integer freeThreshold,
            boolean isDefault
    ) {
        if (sellerId == null || name == null || name.isBlank() || policyType == null) {
            throw invalid();
        }

        int fee = switch (policyType) {
            case ALWAYS_FREE -> {
                requireAbsent(freeThreshold);
                if (fixedFee != null && fixedFee != 0) {
                    throw invalid();
                }
                yield 0;
            }
            case FIXED -> {
                requireAbsent(freeThreshold);
                yield requirePositive(fixedFee);
            }
            case FREE_ABOVE_THRESHOLD -> {
                requirePositive(freeThreshold);
                yield requirePositive(fixedFee);
            }
        };

        return new ShippingPolicy(null, sellerId, name, policyType, fee, freeThreshold, true, isDefault);
    }

    public ShippingPolicy asDefault() {
        return new ShippingPolicy(shippingPolicyId, sellerId, name, policyType, fixedFee, freeThreshold, active, true);
    }

    private static void requireAbsent(Integer amount) {
        if (amount != null) {
            throw invalid();
        }
    }

    private static int requirePositive(Integer amount) {
        if (amount == null || amount <= 0) {
            throw invalid();
        }
        return amount;
    }

    private static SellerException invalid() {
        return new SellerException(SellerErrorCode.INVALID_SHIPPING_POLICY);
    }
}
