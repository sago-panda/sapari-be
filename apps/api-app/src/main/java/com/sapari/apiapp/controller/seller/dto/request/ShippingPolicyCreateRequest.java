package com.sapari.apiapp.controller.seller.dto.request;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.sapari.seller.command.CreateShippingPolicyCommand;
import com.sapari.seller.model.ShippingPolicyType;

/**
 * 유형별 금액 조합은 도메인({@code ShippingPolicy.create})이 검증한다.
 *
 * @param isDefault 비우면 false
 */
public record ShippingPolicyCreateRequest(
        @NotBlank(message = "정책 이름은 필수입니다.")
        @Size(max = 50, message = "정책 이름은 50자 이하여야 합니다.")
        String name,

        @NotNull(message = "배송비 정책 유형은 필수입니다.")
        ShippingPolicyType policyType,

        Integer fixedFee,

        Integer freeThreshold,

        Boolean isDefault
) {

    public CreateShippingPolicyCommand toCommand(UUID sellerId) {
        return new CreateShippingPolicyCommand(
                sellerId,
                name,
                policyType,
                fixedFee,
                freeThreshold,
                Boolean.TRUE.equals(isDefault)
        );
    }
}
