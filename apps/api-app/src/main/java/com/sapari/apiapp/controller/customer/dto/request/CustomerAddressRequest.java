package com.sapari.apiapp.controller.customer.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.sapari.customer.command.CustomerAddressCommand;

/** 배송지 추가·수정 공통 본문(명세 3.2·3.3). 별칭·상세주소는 선택이다. */
public record CustomerAddressRequest(
        @Size(max = 50, message = "배송지 별칭은 50자 이하입니다.")
        String alias,

        @NotBlank(message = "수령인은 필수입니다.")
        @Size(max = 50, message = "수령인은 50자 이하입니다.")
        String recipientName,

        @NotBlank(message = "연락처는 필수입니다.")
        @Pattern(regexp = "^[0-9-]{8,20}$", message = "연락처는 숫자와 '-' 로 8~20자입니다.")
        String phone,

        @NotBlank(message = "우편번호는 필수입니다.")
        @Pattern(regexp = "^[0-9]{5}$", message = "우편번호는 숫자 5자리입니다.")
        String postalCode,

        @NotBlank(message = "주소는 필수입니다.")
        @Size(max = 255, message = "주소는 255자 이하입니다.")
        String address,

        @Size(max = 100, message = "상세주소는 100자 이하입니다.")
        String addressDetail,

        boolean isDefault
) {

    public CustomerAddressCommand toCommand() {
        return new CustomerAddressCommand(alias, recipientName, phone, postalCode, address, addressDetail, isDefault);
    }
}
