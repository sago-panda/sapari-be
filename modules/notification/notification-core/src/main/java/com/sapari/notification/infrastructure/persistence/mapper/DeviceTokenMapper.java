package com.sapari.notification.infrastructure.persistence.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

import com.sapari.notification.domain.model.DeviceToken;
import com.sapari.notification.infrastructure.persistence.entity.DeviceTokenEntity;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface DeviceTokenMapper {

    DeviceToken toDomain(DeviceTokenEntity entity);
}
