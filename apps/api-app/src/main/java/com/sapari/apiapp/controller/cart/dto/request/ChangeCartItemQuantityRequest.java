package com.sapari.apiapp.controller.cart.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ChangeCartItemQuantityRequest(@NotNull @Min(1) Integer quantity) {
}
