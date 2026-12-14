package com.sapari.customer.command;

/**
 * 배송지 추가·수정 입력. {@code alias} 는 선택이며 비면 수령인 이름이 별칭이 된다. {@code addressDetail} 도 선택이다.
 */
public record CustomerAddressCommand(
        String alias,
        String recipientName,
        String phone,
        String postalCode,
        String address,
        String addressDetail,
        boolean isDefault
) {
}
