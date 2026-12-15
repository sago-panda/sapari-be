package com.sapari.order.command;

import java.util.List;
import java.util.UUID;

/**
 * 장바구니 라인 삭제(한 개 또는 선택).
 *
 * @param userId      구매자 id
 * @param cartItemIds 지울 라인 id들
 */
public record RemoveCartItemsCommand(UUID userId, List<UUID> cartItemIds) {

    public RemoveCartItemsCommand {
        cartItemIds = cartItemIds == null ? List.of() : List.copyOf(cartItemIds);
    }
}
