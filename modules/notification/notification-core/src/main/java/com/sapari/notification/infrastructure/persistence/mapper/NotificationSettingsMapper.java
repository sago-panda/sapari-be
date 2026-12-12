package com.sapari.notification.infrastructure.persistence.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

import com.sapari.notification.domain.model.NotificationSettings;
import com.sapari.notification.infrastructure.persistence.entity.NotificationSettingsEntity;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface NotificationSettingsMapper {

    NotificationSettings toDomain(NotificationSettingsEntity entity);
}
