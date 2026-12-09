package com.sapari.notification.command;

/** 푸시를 받는 기기 종류. 공급자는 FCM 하나라 셋 모두 같은 API 로 보낸다. */
public enum DevicePlatform {
    ANDROID,
    IOS,
    WEB
}
