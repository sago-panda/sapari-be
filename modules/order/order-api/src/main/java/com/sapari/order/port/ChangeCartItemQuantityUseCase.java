package com.sapari.order.port;

import com.sapari.order.command.ChangeCartItemQuantityCommand;
import com.sapari.order.view.CartItemQuantityView;

/**
 * 장바구니 라인 수량 변경. 가용 재고를 넘는 수량은 재고까지로 맞춘다.
 */
public interface ChangeCartItemQuantityUseCase {

    CartItemQuantityView change(ChangeCartItemQuantityCommand command);
}
