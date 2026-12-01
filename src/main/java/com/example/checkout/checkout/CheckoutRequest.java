package com.example.checkout.checkout;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public record CheckoutRequest(@NotNull UUID cartId) {
}
