package com.sapari.notification.port;

import java.util.UUID;

import com.sapari.common.page.CursorPage;
import com.sapari.notification.command.InboxQuery;
import com.sapari.notification.command.ReadNotificationCommand;
import com.sapari.notification.view.InboxItemView;
import com.sapari.notification.view.UnreadCountView;

public interface InboxUseCase {

    /** 개인 알림과 내가 볼 수 있는 브로드캐스트를 (created_at, source, id) 내림차순으로 합친 한 페이지. */
    CursorPage<InboxItemView> list(InboxQuery query);

    /** 개인 알림과 내가 볼 수 있는 브로드캐스트 중 안 읽은 수. 목록의 행마다 읽음 표시와 같은 기준이다. */
    UnreadCountView unreadCount(UUID userId);

    /** 이미 읽었거나 내 것이 아니면 아무 일도 없다. */
    void read(ReadNotificationCommand command);

    /** 지금까지 들어온 알림을 모두 읽음으로. 개인 행을 하나씩 바꾸지 않고 워터마크 한 행을 쓴다. */
    void readAll(UUID userId);
}
