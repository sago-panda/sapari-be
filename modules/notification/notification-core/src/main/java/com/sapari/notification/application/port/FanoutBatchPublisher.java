package com.sapari.notification.application.port;

import com.sapari.notification.domain.model.BatchMessage;

/** 묶음을 펼치는 쪽으로 보낸다. 리스를 커밋한 뒤에 부른다 — 보내고 죽어도 리스가 끝나면 다시 꺼낸다. */
public interface FanoutBatchPublisher {

    void publish(BatchMessage message);
}
