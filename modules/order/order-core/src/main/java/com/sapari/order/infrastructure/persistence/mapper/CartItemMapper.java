package com.sapari.order.infrastructure.persistence.mapper;

import com.sapari.order.domain.model.CartItem;
import com.sapari.order.infrastructure.persistence.entity.CartItemEntity;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface CartItemMapper {

    CartItem toDomain(CartItemEntity entity);
}
