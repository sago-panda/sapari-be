package com.sapari.liveapp.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.sapari.chat.exception.ChatMessageCountUnavailableException;
import com.sapari.chat.port.GetChatMessageCountUseCase;
import com.sapari.live.application.port.ChatCountUnavailableException;

class ChatLiveChatCounterTest {

    private final GetChatMessageCountUseCase chat = mock(GetChatMessageCountUseCase.class);
    private final ChatLiveChatCounter counter = new ChatLiveChatCounter(chat);

    @Test
    @DisplayName("채팅 수를 그대로 넘긴다")
    void delegates() {
        UUID room = UUID.randomUUID();
        given(chat.countMessages(room)).willReturn(42L);

        assertThat(counter.countMessages(room)).isEqualTo(42L);
    }

    @Test
    @DisplayName("채팅 장애는 live 쪽 예외로 번역한다 — 원인 보존")
    void translatesFailure() {
        UUID room = UUID.randomUUID();
        ChatMessageCountUnavailableException cause = new ChatMessageCountUnavailableException(new RuntimeException("down"));
        given(chat.countMessages(room)).willThrow(cause);

        assertThatThrownBy(() -> counter.countMessages(room))
                .isInstanceOf(ChatCountUnavailableException.class)
                .hasCause(cause);
    }
}
