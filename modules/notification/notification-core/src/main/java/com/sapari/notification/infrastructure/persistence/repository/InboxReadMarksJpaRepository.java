package com.sapari.notification.infrastructure.persistence.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.sapari.notification.infrastructure.persistence.entity.InboxReadMarksEntity;

public interface InboxReadMarksJpaRepository extends JpaRepository<InboxReadMarksEntity, UUID> {
}
