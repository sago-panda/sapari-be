package com.sapari.apiapp.controller.notification;

import lombok.RequiredArgsConstructor;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sapari.apiapp.controller.notification.dto.ReadNotificationRequest;
import com.sapari.common.page.CursorPage;
import com.sapari.common.response.ResponseEnvelope;
import com.sapari.common.web.security.CurrentUserId;
import com.sapari.notification.command.InboxQuery;
import com.sapari.notification.port.InboxUseCase;
import com.sapari.notification.view.InboxItemView;
import com.sapari.notification.view.UnreadCountView;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationInboxController {

    private final InboxUseCase inboxUseCase;

    /** 개인 알림과 내가 볼 수 있는 브로드캐스트를 최신순으로. 커서가 없으면 첫 페이지, size 는 서버가 보정한다. */
    @GetMapping
    public ResponseEnvelope<CursorPage<InboxItemView>> list(
            @CurrentUserId UUID userId,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer size) {
        return ResponseEnvelope.success(inboxUseCase.list(new InboxQuery(userId, cursor, size)));
    }

    /** 100 에서 자른다 — 100 이면 화면은 "99+". 목록의 행마다 읽음 표시와 같은 기준이다. */
    @GetMapping("/unread-count")
    public ResponseEnvelope<UnreadCountView> unreadCount(@CurrentUserId UUID userId) {
        return ResponseEnvelope.success(inboxUseCase.unreadCount(userId));
    }

    /** 이미 읽었거나 내 것이 아니어도 204 — 남의 알림이 있는지 알려 주지 않는다. */
    @PostMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@CurrentUserId UUID userId, @Valid @RequestBody ReadNotificationRequest request) {
        inboxUseCase.read(request.toCommand(userId));
    }

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readAll(@CurrentUserId UUID userId) {
        inboxUseCase.readAll(userId);
    }
}
