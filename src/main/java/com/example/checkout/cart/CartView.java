package com.example.checkout.cart;

import java.util.List;
import java.util.UUID;

public record CartView(UUID id, String status, List<CartItemView> items) {
}
