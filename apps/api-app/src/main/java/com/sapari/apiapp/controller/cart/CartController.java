package com.sapari.apiapp.controller.cart;

import com.sapari.apiapp.controller.cart.dto.request.AddCartItemRequest;
import com.sapari.apiapp.controller.cart.dto.request.ChangeCartItemQuantityRequest;
import com.sapari.apiapp.controller.cart.dto.request.RemoveCartItemsRequest;
import com.sapari.common.response.ResponseEnvelope;
import com.sapari.common.web.security.CurrentUserId;
import com.sapari.order.command.ChangeCartItemQuantityCommand;
import com.sapari.order.command.RemoveCartItemsCommand;
import com.sapari.order.port.AddCartItemUseCase;
import com.sapari.order.port.ChangeCartItemQuantityUseCase;
import com.sapari.order.port.GetCartUseCase;
import com.sapari.order.port.RemoveCartItemsUseCase;
import com.sapari.order.view.CartItemQuantityView;
import com.sapari.order.view.CartView;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 구매자 장바구니 API(명세 9.1~9.6). 구매자(USER) 전용 — {@code ApiSecurityConfig}.
 */
@RestController
@RequestMapping("/api/v1/customers/me/cart")
@RequiredArgsConstructor
public class CartController {

    private final GetCartUseCase getCart;
    private final AddCartItemUseCase addCartItem;
    private final ChangeCartItemQuantityUseCase changeCartItemQuantity;
    private final RemoveCartItemsUseCase removeCartItems;

    @GetMapping
    public ResponseEnvelope<CartView> get(@CurrentUserId UUID userId) {
        return ResponseEnvelope.success(getCart.get(userId));
    }

    /**
     * 같은 조합을 다시 담으면 합쳐지므로 새 리소스가 생긴다고 할 수 없어 200 으로 답한다.
     */
    @PostMapping
    public ResponseEnvelope<CartItemQuantityView> add(@CurrentUserId UUID userId,
                                                      @Valid @RequestBody AddCartItemRequest request) {
        return ResponseEnvelope.success(addCartItem.add(request.toCommand(userId)));
    }

    @PatchMapping("/{cartItemId}")
    public ResponseEnvelope<CartItemQuantityView> changeQuantity(@CurrentUserId UUID userId,
                                                                 @PathVariable UUID cartItemId,
                                                                 @Valid @RequestBody ChangeCartItemQuantityRequest request) {
        return ResponseEnvelope.success(changeCartItemQuantity.change(
                new ChangeCartItemQuantityCommand(userId, cartItemId, request.quantity())));
    }

    @DeleteMapping("/all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeAll(@CurrentUserId UUID userId) {
        removeCartItems.removeAll(userId);
    }

    @DeleteMapping("/{cartItemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeOne(@CurrentUserId UUID userId, @PathVariable UUID cartItemId) {
        removeCartItems.remove(new RemoveCartItemsCommand(userId, List.of(cartItemId)));
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeSelected(@CurrentUserId UUID userId, @Valid @RequestBody RemoveCartItemsRequest request) {
        removeCartItems.remove(new RemoveCartItemsCommand(userId, request.cartItemIds()));
    }
}
