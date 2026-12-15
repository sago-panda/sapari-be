package com.sapari.order.port;

import com.sapari.order.command.RemoveCartItemsCommand;
import java.util.UUID;

/**
 * 장바구니 라인 삭제. 없는 라인·남의 라인은 무시한다(멱등).
 */
public interface RemoveCartItemsUseCase {

    void remove(RemoveCartItemsCommand command);

    void removeAll(UUID userId);
}
