package com.sapari.notification.port;

import com.sapari.common.page.CursorPage;
import com.sapari.notification.command.InboxQuery;
import com.sapari.notification.view.InboxItemView;

public interface InboxUseCase {

    /** 개인 알림과 내가 볼 수 있는 브로드캐스트를 (created_at, source, id) 내림차순으로 합친 한 페이지. */
    CursorPage<InboxItemView> list(InboxQuery query);
}
