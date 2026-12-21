package com.sapari.notification.support;

import java.util.ArrayList;
import java.util.List;

import com.sapari.notification.application.port.FanoutBatchPublisher;
import com.sapari.notification.domain.model.BatchMessage;

/** 발행한 묶음을 기록만 한다. 실제 Kafka 발행은 다음 티켓이다. */
public final class RecordingBatchPublisher implements FanoutBatchPublisher {

    private final List<BatchMessage> published = new ArrayList<>();

    @Override
    public synchronized void publish(BatchMessage message) {
        published.add(message);
    }

    public synchronized List<BatchMessage> drain() {
        List<BatchMessage> copy = List.copyOf(published);
        published.clear();
        return copy;
    }
}
