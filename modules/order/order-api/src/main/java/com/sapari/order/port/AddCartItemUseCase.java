package com.sapari.order.port;

import com.sapari.order.command.AddCartItemCommand;
import com.sapari.order.view.CartItemQuantityView;

/**
 * 장바구니 담기. 같은 조합을 다시 담으면 수량을 합치고, 가용 재고를 넘는 수량은 재고까지로 맞춘다. 라인은 최대 100개다.
 */
public interface AddCartItemUseCase {

    CartItemQuantityView add(AddCartItemCommand command);
}
