package com.sapari.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.sapari.common.page.CursorCodec;
import com.sapari.common.page.InvalidCursorException;
import com.sapari.notification.view.InboxSource;

class InboxPositionTest {

    @Test
    void 커서는_마이크로초와_출처까지_그대로_돌아온다() {
        InboxPosition position = new InboxPosition(
                Instant.parse("2026-12-09T03:00:00.123456Z"), InboxSource.BROADCAST, UUID.randomUUID());

        assertThat(InboxPosition.decode(position.encode())).isEqualTo(position);
    }

    /** 커서는 클라이언트가 보낸 신뢰 불가 입력 — 형식이 틀리면 500 이 아니라 400(InvalidCursorException). */
    @Test
    void 출처_접두나_id_가_틀린_커서는_400_예외다() {
        assertThatThrownBy(() -> InboxPosition.decode(CursorCodec.encode("1", "X_" + UUID.randomUUID())))
                .isInstanceOf(InvalidCursorException.class);
        assertThatThrownBy(() -> InboxPosition.decode(CursorCodec.encode("1", "P_not-a-uuid")))
                .isInstanceOf(InvalidCursorException.class);
        assertThatThrownBy(() -> InboxPosition.decode(CursorCodec.encode("abc", "P_" + UUID.randomUUID())))
                .isInstanceOf(InvalidCursorException.class);
    }
}
