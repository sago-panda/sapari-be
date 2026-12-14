package com.sapari.seller.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.sapari.seller.domain.exception.SellerErrorCode;
import com.sapari.seller.domain.exception.SellerException;
import com.sapari.seller.model.ShippingPolicyType;

@DisplayName("배송비 정책 도메인 테스트")
class ShippingPolicyTest {

    private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

    @Test
    @DisplayName("조건부 무료 정책은 배송비와 무료 기준 금액을 담아 활성 상태로 만들어진다")
    void createsFreeAboveThresholdPolicy() {
        ShippingPolicy policy = ShippingPolicy.create(
                SELLER_ID, "기본 배송비", ShippingPolicyType.FREE_ABOVE_THRESHOLD, 3_000, 50_000, true);

        assertThat(policy.shippingPolicyId()).isNull();
        assertThat(policy.sellerId()).isEqualTo(SELLER_ID);
        assertThat(policy.name()).isEqualTo("기본 배송비");
        assertThat(policy.policyType()).isEqualTo(ShippingPolicyType.FREE_ABOVE_THRESHOLD);
        assertThat(policy.fixedFee()).isEqualTo(3_000);
        assertThat(policy.freeThreshold()).isEqualTo(50_000);
        assertThat(policy.active()).isTrue();
        assertThat(policy.isDefault()).isTrue();
    }

    @Test
    @DisplayName("무조건 무료 정책은 배송비를 비워 보내도 0원으로 만들어진다")
    void alwaysFreeWithoutFeeIsZero() {
        ShippingPolicy policy = ShippingPolicy.create(
                SELLER_ID, "무료배송", ShippingPolicyType.ALWAYS_FREE, null, null, false);

        assertThat(policy.fixedFee()).isZero();
        assertThat(policy.freeThreshold()).isNull();
    }

    @Test
    @DisplayName("고정 금액 정책은 무료 기준 금액 없이 만들어진다")
    void createsFixedPolicy() {
        ShippingPolicy policy = ShippingPolicy.create(
                SELLER_ID, "고정 3천원", ShippingPolicyType.FIXED, 3_000, null, false);

        assertThat(policy.fixedFee()).isEqualTo(3_000);
        assertThat(policy.freeThreshold()).isNull();
    }

    @ParameterizedTest(name = "{0} fee={1} threshold={2}")
    @DisplayName("유형과 맞지 않는 금액 조합은 거절한다")
    @CsvSource(nullValues = "null", value = {
            "ALWAYS_FREE, 3000, null",
            "ALWAYS_FREE, 0, 50000",
            "FIXED, 0, null",
            "FIXED, null, null",
            "FIXED, -1, null",
            "FIXED, 3000, 50000",
            "FREE_ABOVE_THRESHOLD, 3000, null",
            "FREE_ABOVE_THRESHOLD, 3000, 0",
            "FREE_ABOVE_THRESHOLD, 0, 50000"
    })
    void rejectsMismatchedAmounts(ShippingPolicyType type, Integer fixedFee, Integer freeThreshold) {
        assertThatThrownBy(() -> ShippingPolicy.create(SELLER_ID, "정책", type, fixedFee, freeThreshold, false))
                .isInstanceOf(SellerException.class)
                .extracting("errorCode")
                .isEqualTo(SellerErrorCode.INVALID_SHIPPING_POLICY);
    }

    @Test
    @DisplayName("기본 정책으로 지정하면 isDefault만 바뀐 새 정책을 돌려준다")
    void asDefaultReturnsCopy() {
        ShippingPolicy policy = ShippingPolicy.create(
                SELLER_ID, "고정 3천원", ShippingPolicyType.FIXED, 3_000, null, false);

        ShippingPolicy defaulted = policy.asDefault();

        assertThat(defaulted.isDefault()).isTrue();
        assertThat(policy.isDefault()).isFalse();
        assertThat(defaulted).usingRecursiveComparison().ignoringFields("isDefault").isEqualTo(policy);
    }
}
