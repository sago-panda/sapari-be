package com.sapari.apiapp.controller.cart.dto.request;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * 선택 삭제. 장바구니 라인 상한이 100이라 한 번에 100개까지 받는다.
 */
public record RemoveCartItemsRequest(@NotEmpty @Size(max = 100) List<@NotNull UUID> cartItemIds) {
}
