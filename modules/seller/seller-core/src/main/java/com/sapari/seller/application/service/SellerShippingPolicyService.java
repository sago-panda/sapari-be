package com.sapari.seller.application.service;

import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sapari.seller.command.CreateShippingPolicyCommand;
import com.sapari.seller.domain.model.ShippingPolicy;
import com.sapari.seller.domain.repository.ShippingPolicyRepository;
import com.sapari.seller.port.SellerShippingPolicyUseCase;
import com.sapari.seller.view.ShippingPolicyView;

@Service
@RequiredArgsConstructor
public class SellerShippingPolicyService implements SellerShippingPolicyUseCase {

    private final ShippingPolicyRepository shippingPolicyRepository;

    /**
     * 첫 정책은 요청과 관계없이 기본 정책이 된다 — 판매자에게 기본 정책이 없는 상태를 만들지 않는다.
     * 동시에 두 기본 정책이 저장되면 부분 유니크 인덱스가 막고, 저장소가 409로 바꾼다.
     */
    @Override
    @Transactional
    public ShippingPolicyView create(CreateShippingPolicyCommand command) {
        ShippingPolicy policy = ShippingPolicy.create(
                command.sellerId(),
                command.name(),
                command.policyType(),
                command.fixedFee(),
                command.freeThreshold(),
                command.isDefault()
        );

        if (!shippingPolicyRepository.existsBySellerId(command.sellerId())) {
            policy = policy.asDefault();
        } else if (policy.isDefault()) {
            shippingPolicyRepository.clearDefault(command.sellerId());
        }

        return toView(shippingPolicyRepository.save(policy));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShippingPolicyView> getMyPolicies(UUID sellerId) {
        return shippingPolicyRepository.findAllBySellerId(sellerId).stream()
                .map(SellerShippingPolicyService::toView)
                .toList();
    }

    private static ShippingPolicyView toView(ShippingPolicy policy) {
        return new ShippingPolicyView(
                policy.shippingPolicyId(),
                policy.name(),
                policy.policyType(),
                policy.fixedFee(),
                policy.freeThreshold(),
                policy.active(),
                policy.isDefault()
        );
    }
}
