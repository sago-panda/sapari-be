package com.sapari.notification.view;

/** 안 읽은 수. 100 에서 자른다 — 100 이면 화면은 "99+". */
public record UnreadCountView(int count) {
}
