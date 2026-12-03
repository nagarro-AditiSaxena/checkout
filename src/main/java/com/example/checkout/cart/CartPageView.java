package com.example.checkout.cart;

import java.util.List;

public record CartPageView(List<CartView> carts, int page, int size, long totalElements, int totalPages) {
}