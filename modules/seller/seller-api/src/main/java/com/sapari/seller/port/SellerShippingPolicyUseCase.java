package com.sapari.seller.port;

import java.util.List;
import java.util.UUID;

import com.sapari.seller.command.CreateShippingPolicyCommand;
import com.sapari.seller.view.ShippingPolicyView;

public interface SellerShippingPolicyUseCase {

    ShippingPolicyView create(CreateShippingPolicyCommand command);

    /** 판매자 본인의 정책 전체. 기본 정책이 먼저, 나머지는 만든 순서. */
    List<ShippingPolicyView> getMyPolicies(UUID sellerId);
}
