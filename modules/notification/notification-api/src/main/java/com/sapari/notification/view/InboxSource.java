package com.sapari.notification.view;

/** 알림함 항목의 출처. 두 테이블은 id 공간이 달라서 같은 시각의 순서를 이 값으로 정한다(PERSONAL 이 먼저). */
public enum InboxSource {
    PERSONAL,
    BROADCAST
}
