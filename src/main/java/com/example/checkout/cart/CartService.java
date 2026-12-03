package com.example.checkout.cart;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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

	@Transactional(readOnly = true)
	public CartPageView getCarts(UUID userId, int page, int size) {
		if (page < 0 || size < 1 || size > 100) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_pagination",
					"Page must be non-negative and size must be between 1 and 100.");
		}

		Page<CartEntity> cartPage = carts.findAllByUser_IdOrderByUpdatedAtDescIdAsc(userId,
				PageRequest.of(page, size));
		List<UUID> cartIds = cartPage.getContent().stream().map(CartEntity::getId).toList();
		Map<UUID, List<CartItemView>> itemsByCart = cartIds.isEmpty() ? Map.of()
				: items.findAllByCart_IdInOrderByCart_IdAscSkuAsc(cartIds).stream()
						.collect(Collectors.groupingBy(item -> item.getCart().getId(), LinkedHashMap::new,
								Collectors.mapping(item -> new CartItemView(item.getSku(), item.getQuantity()),
										Collectors.toList())));
		List<CartView> cartViews = cartPage.getContent().stream()
				.map(cart -> new CartView(cart.getId(), cart.getStatus().name(),
						itemsByCart.getOrDefault(cart.getId(), List.of())))
				.toList();
		return new CartPageView(cartViews, page, size, cartPage.getTotalElements(), cartPage.getTotalPages());
	}

	@Transactional(readOnly = true)
	public CartView getCart(UUID userId, UUID cartId) {
		return carts.findByIdAndUser_Id(cartId, userId)
				.map(this::view)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "cart_not_found", "Cart was not found."));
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
	public CartView incrementItem(UUID userId, String sku) {
		String validSku = validateSku(sku);
		CartEntity cart = getOrCreateActiveCart(userId);
		CartItemEntity item = items.findByCart_IdAndSku(cart.getId(), validSku).orElse(null);
		if (item == null) {
			item = new CartItemEntity(UUID.randomUUID(), cart, validSku, 1);
		} else {
			if (item.getQuantity() == Integer.MAX_VALUE) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_quantity", "Quantity cannot be increased further.");
			}
			item.setQuantity(item.getQuantity() + 1);
		}
		items.save(item);
		cart.touch(Instant.now());
		return view(cart);
	}

	@Transactional
	public CartView decrementItem(UUID userId, String sku) {
		String validSku = validateSku(sku);
		users.lockById(userId).orElseThrow(
				() -> new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "User was not found."));
		CartEntity cart = carts.lockByUserIdAndStatus(userId, CartStatus.ACTIVE).orElse(null);
		if (cart == null) {
			return new CartView(null, "EMPTY", List.of());
		}

		CartItemEntity item = items.findByCart_IdAndSku(cart.getId(), validSku).orElse(null);
		if (item != null) {
			if (item.getQuantity() == 1) {
				items.delete(item);
			} else {
				item.setQuantity(item.getQuantity() - 1);
				items.save(item);
			}
			cart.touch(Instant.now());
		}
		return view(cart);
	}

	@Transactional
	public void clearItems(UUID userId) {
		if (users.lockById(userId).isEmpty()) {
			return;
		}
		carts.lockByUserIdAndStatus(userId, CartStatus.ACTIVE).ifPresent(cart -> {
			List<CartItemEntity> cartItems = items.findAllByCart_IdOrderBySkuAsc(cart.getId());
			if (!cartItems.isEmpty()) {
				items.deleteAll(cartItems);
				cart.touch(Instant.now());
			}
		});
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
