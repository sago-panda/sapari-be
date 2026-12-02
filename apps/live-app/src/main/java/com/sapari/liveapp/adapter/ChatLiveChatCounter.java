package com.sapari.liveapp.adapter;

import lombok.RequiredArgsConstructor;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.sapari.chat.exception.ChatMessageCountUnavailableException;
import com.sapari.chat.port.GetChatMessageCountUseCase;
import com.sapari.live.application.port.ChatCountUnavailableException;
import com.sapari.live.application.port.LiveChatCounter;

/** live 의 채팅 수 포트를 chat-api 로 잇는다({@link ChatLiveViewerCounter} 와 같은 이유로 앱에 둔다). 실패는 번역만 한다. */
@Component
@RequiredArgsConstructor
public class ChatLiveChatCounter implements LiveChatCounter {

    private final GetChatMessageCountUseCase getChatMessageCountUseCase;

    @Override
    public long countMessages(UUID roomId) {
        try {
            return getChatMessageCountUseCase.countMessages(roomId);
        } catch (ChatMessageCountUnavailableException e) {
            throw new ChatCountUnavailableException(e);
        }
    }
}
