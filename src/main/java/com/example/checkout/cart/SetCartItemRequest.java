package com.example.checkout.cart;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record SetCartItemRequest(@NotNull @Positive Integer quantity) {
}
