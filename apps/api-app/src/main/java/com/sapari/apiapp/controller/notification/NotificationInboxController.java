package com.sapari.apiapp.controller.notification;

import lombok.RequiredArgsConstructor;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.sapari.common.page.CursorPage;
import com.sapari.common.response.ResponseEnvelope;
import com.sapari.common.web.security.CurrentUserId;
import com.sapari.notification.command.InboxQuery;
import com.sapari.notification.port.InboxUseCase;
import com.sapari.notification.view.InboxItemView;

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
}
