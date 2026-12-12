package com.sapari.notification.domain.model;

/** PREPARED(미리 준비, 아직 꺼내지 않음) → ACTIVE → DONE, 또는 CANCELLED(재예약). */
public enum PlanStatus {
    PREPARED, ACTIVE, DONE, CANCELLED
}
