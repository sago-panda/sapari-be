package com.sapari.notification.port;

import com.sapari.notification.command.CreateLiveSoonCommand;
import com.sapari.notification.command.PrepareLiveStartCommand;
import com.sapari.notification.command.RescheduleLiveCommand;
import com.sapari.notification.command.StartLiveCommand;

/** 라이브 알림의 팬아웃 계획. 부르는 쪽은 notification-app 의 시계 스케줄러와 live 이벤트 소비자다. */
public interface LivePlanUseCase {

    /** START 계획을 PREPARED 로 만들고 묶음을 전부 미리 만든다. 계획 행이 이미 있으면 아무것도 쓰지 않는다. */
    void prepareStart(PrepareLiveStartCommand command);

    /** SOON 계획(바로 진행)과 브로드캐스트를 쓴다. 계획 행이 이미 있으면 아무것도 쓰지 않는다. */
    void createSoon(CreateLiveSoonCommand command);

    /** 준비한 START 계획을 진행 상태로 바꾸고(없으면 만들고) 시작 브로드캐스트를 쓴다. 다시 불러도 안전하다. */
    void start(StartLiveCommand command);

    /** 옛 예약 시각의 SOON·START 계획을 취소하고 옛 SOON 브로드캐스트를 무효로 둔다. 끝난 계획은 그대로 둔다. */
    void reschedule(RescheduleLiveCommand command);
}
