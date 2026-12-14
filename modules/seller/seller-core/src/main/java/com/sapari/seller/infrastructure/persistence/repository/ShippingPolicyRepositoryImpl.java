package com.sapari.seller.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

import com.sapari.seller.domain.exception.SellerErrorCode;
import com.sapari.seller.domain.exception.SellerException;
import com.sapari.seller.domain.model.ShippingPolicy;
import com.sapari.seller.domain.repository.ShippingPolicyRepository;
import com.sapari.seller.infrastructure.persistence.mapper.ShippingPolicyMapper;

@Repository
@RequiredArgsConstructor
public class ShippingPolicyRepositoryImpl implements ShippingPolicyRepository {

    /** V202612141200 의 부분 유니크 인덱스 — 판매자당 기본 정책 하나. */
    private static final String DEFAULT_UNIQUE_INDEX = "uk_seller_shipping_policies_default";

    private final ShippingPolicyJpaRepository shippingPolicyJpaRepository;
    private final ShippingPolicyMapper shippingPolicyMapper;

    /** 새 정책만 저장한다(수정은 SPR-239 범위 밖). 즉시 flush 해 기본 정책 충돌을 여기서 409 로 바꾼다. */
    @Override
    public ShippingPolicy save(ShippingPolicy shippingPolicy) {
        try {
            return shippingPolicyMapper.toDomain(
                    shippingPolicyJpaRepository.saveAndFlush(shippingPolicyMapper.toEntity(shippingPolicy))
            );
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(DEFAULT_UNIQUE_INDEX)) {
                throw new SellerException(SellerErrorCode.SHIPPING_POLICY_DEFAULT_CONFLICT, e);
            }
            throw e;
        }
    }

    @Override
    public boolean existsBySellerId(UUID sellerId) {
        return shippingPolicyJpaRepository.existsBySellerId(sellerId);
    }

    /**
     * Hibernate 는 flush 때 INSERT 를 UPDATE 보다 먼저 보낸다. 해제를 여기서 flush 하지 않으면
     * 뒤이은 새 기본 정책 INSERT 가 아직 남아 있는 옛 기본 정책과 부딪힌다.
     */
    @Override
    public void clearDefault(UUID sellerId) {
        shippingPolicyJpaRepository.findBySellerIdAndDefaultPolicyTrue(sellerId)
                .ifPresent(entity -> {
                    entity.clearDefault();
                    shippingPolicyJpaRepository.flush();
                });
    }

    @Override
    public List<ShippingPolicy> findAllBySellerId(UUID sellerId) {
        return shippingPolicyJpaRepository.findAllBySellerIdDefaultFirst(sellerId).stream()
                .map(shippingPolicyMapper::toDomain)
                .toList();
    }
}
