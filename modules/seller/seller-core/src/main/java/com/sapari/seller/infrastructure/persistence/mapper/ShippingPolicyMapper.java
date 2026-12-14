package com.sapari.seller.infrastructure.persistence.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

import com.sapari.seller.domain.model.ShippingPolicy;
import com.sapari.seller.infrastructure.persistence.entity.ShippingPolicyEntity;

@Mapper(
        componentModel = "spring",
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface ShippingPolicyMapper {

    default ShippingPolicyEntity toEntity(ShippingPolicy policy) {
        return ShippingPolicyEntity.of(
                policy.sellerId(),
                policy.name(),
                policy.policyType(),
                policy.fixedFee(),
                policy.freeThreshold(),
                policy.active(),
                policy.isDefault()
        );
    }

    @Mapping(target = "shippingPolicyId", source = "id")
    @Mapping(target = "policyType", source = "conditionType")
    @Mapping(target = "fixedFee", source = "baseFee")
    @Mapping(target = "isDefault", source = "defaultPolicy")
    ShippingPolicy toDomain(ShippingPolicyEntity entity);
}
