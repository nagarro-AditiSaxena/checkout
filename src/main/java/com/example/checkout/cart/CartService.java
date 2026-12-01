package com.example.checkout.cart;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.checkout.api.ApiException;
import com.example.checkout.persistence.UserEntity;
import com.example.checkout.persistence.UserRepository;

@Service
public class CartService {

	private final CartRepository carts;
	private final CartItemRepository items;
	private final UserRepository users;

	public CartService(CartRepository carts, CartItemRepository items, UserRepository users) {
		this.carts = carts;
		this.items = items;
		this.users = users;
	}

	@Transactional(readOnly = true)
	public CartView getCart(UUID userId) {
		return carts.findByUserIdAndStatus(userId, CartStatus.ACTIVE)
				.map(this::view)
				.orElseGet(() -> new CartView(null, "EMPTY", List.of()));
	}

	@Transactional
	public CartView setItem(UUID userId, String sku, int quantity) {
		String validSku = validateSku(sku);
		if (quantity <= 0) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_quantity", "Quantity must be greater than zero.");
		}

		CartEntity cart = getOrCreateActiveCart(userId);
		CartItemEntity item = items.findByCart_IdAndSku(cart.getId(), validSku)
				.orElseGet(() -> new CartItemEntity(UUID.randomUUID(), cart, validSku, quantity));
		item.setQuantity(quantity);
		items.save(item);
		cart.touch(Instant.now());
		return view(cart);
	}

	@Transactional
	public void removeItem(UUID userId, String sku) {
		String validSku = validateSku(sku);
		if (users.lockById(userId).isEmpty()) {
			return;
		}
		carts.lockByUserIdAndStatus(userId, CartStatus.ACTIVE).ifPresent(cart -> {
			items.findByCart_IdAndSku(cart.getId(), validSku).ifPresent(items::delete);
			cart.touch(Instant.now());
		});
	}

	private CartEntity getOrCreateActiveCart(UUID userId) {
		UserEntity user = users.lockById(userId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "User was not found."));
		return carts.lockByUserIdAndStatus(userId, CartStatus.ACTIVE)
				.orElseGet(() -> carts.saveAndFlush(new CartEntity(UUID.randomUUID(), user, Instant.now())));
	}

	private CartView view(CartEntity cart) {
		List<CartItemView> itemViews = items.findAllByCart_IdOrderBySkuAsc(cart.getId()).stream()
				.map(item -> new CartItemView(item.getSku(), item.getQuantity()))
				.toList();
		return new CartView(cart.getId(), cart.getStatus().name(), itemViews);
	}

	private static String validateSku(String sku) {
		String value = sku == null ? "" : sku.trim();
		if (value.isEmpty() || value.length() > 100) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_sku", "SKU must contain 1 to 100 characters.");
		}
		return value;
	}
}
