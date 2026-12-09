package com.sapari.notification.infrastructure.persistence.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

import com.sapari.notification.domain.model.InboxEntry;
import com.sapari.notification.domain.model.ReadMarks;
import com.sapari.notification.infrastructure.persistence.entity.InboxReadMarksEntity;
import com.sapari.notification.infrastructure.persistence.entity.NotificationBroadcastEntity;
import com.sapari.notification.infrastructure.persistence.entity.NotificationEntity;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface InboxEntryMapper {

    @Mapping(target = "source", constant = "PERSONAL")
    @Mapping(target = "readIndividually", source = "read")
    InboxEntry fromPersonal(NotificationEntity entity);

    @Mapping(target = "source", constant = "BROADCAST")
    @Mapping(target = "readIndividually", constant = "false")
    InboxEntry fromBroadcast(NotificationBroadcastEntity entity);

    ReadMarks toReadMarks(InboxReadMarksEntity entity);
}
