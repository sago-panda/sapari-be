package com.sapari.customer.view;

import java.util.UUID;

/** 복호화된 배송지. 주문(SPR-242)은 이 값을 주문 시점 스냅샷으로 복사한다. */
public record CustomerAddressView(
        UUID id,
        String alias,
        String recipientName,
        String phone,
        String postalCode,
        String address,
        String addressDetail,
        boolean isDefault
) {
}
