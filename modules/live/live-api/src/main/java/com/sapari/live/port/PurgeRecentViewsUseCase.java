package com.sapari.live.port;

/** 노출 기간이 지난 최근 본 라이브 기록을 지운다(SPR-208). 호출자는 배치뿐이다. */
public interface PurgeRecentViewsUseCase {
    void purge();
}
