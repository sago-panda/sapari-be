package com.sapari.apiapp.controller.cart.dto.request;

import com.sapari.order.command.AddCartItemCommand;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record AddCartItemRequest(
        @NotNull UUID productId,
        @NotNull UUID combinationId,
        @NotNull @Min(1) Integer quantity
) {

    public AddCartItemCommand toCommand(UUID userId) {
        return new AddCartItemCommand(userId, productId, combinationId, quantity);
    }
}
