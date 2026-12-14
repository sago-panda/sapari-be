package com.sapari.seller.view;

import java.util.UUID;

import com.sapari.seller.model.ShippingPolicyType;

public record ShippingPolicyView(
        UUID id,
        String name,
        ShippingPolicyType policyType,
        int fixedFee,
        Integer freeThreshold,
        boolean isActive,
        boolean isDefault
) {
}
