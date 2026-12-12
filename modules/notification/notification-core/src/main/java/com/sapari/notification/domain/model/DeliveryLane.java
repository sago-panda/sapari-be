package com.sapari.notification.domain.model;

/** 발송 레인 넷. 과부하 판정은 레인마다 수요 d 를 받는다. */
public enum DeliveryLane {
    INDIVIDUAL, BULK, FANOUT, CAMPAIGN
}
