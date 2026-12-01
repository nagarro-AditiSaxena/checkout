package com.example.checkout.cart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.example.checkout.api.ApiException;
import com.example.checkout.persistence.UserEntity;
import com.example.checkout.persistence.UserRepository;

class CartServiceTests {

	private final CartRepository carts = mock(CartRepository.class);
	private final CartItemRepository items = mock(CartItemRepository.class);
	private final UserRepository users = mock(UserRepository.class);
	private final CartService cartService = new CartService(carts, items, users);

	@Test
	void getCartReturnsEmptyWhenUserHasNoActiveCart() {
		UUID userId = UUID.randomUUID();
		when(carts.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.empty());

		CartView result = cartService.getCart(userId);

		assertNull(result.id());
		assertEquals("EMPTY", result.status());
		assertEquals(List.of(), result.items());
	}

	@Test
	void setItemCreatesActiveCartAndStoresSkuAndQuantity() {
		UUID userId = UUID.randomUUID();
		List<CartItemEntity> storedItems = new ArrayList<>();
		when(users.lockById(userId)).thenReturn(Optional.of(new UserEntity(userId, "alice@example.com", "hash")));
		when(carts.lockByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.empty());
		when(carts.saveAndFlush(any(CartEntity.class))).thenAnswer(call -> call.getArgument(0));
		when(items.findByCart_IdAndSku(any(UUID.class), any(String.class))).thenReturn(Optional.empty());
		when(items.save(any(CartItemEntity.class))).thenAnswer(call -> {
			CartItemEntity item = call.getArgument(0);
			storedItems.add(item);
			return item;
		});
		when(items.findAllByCart_IdOrderBySkuAsc(any(UUID.class))).thenAnswer(call -> storedItems);

		CartView result = cartService.setItem(userId, " SKU-123 ", 2);

		assertEquals("ACTIVE", result.status());
		assertEquals(new CartItemView("SKU-123", 2), result.items().getFirst());
		verify(users).lockById(userId);
		verify(items).save(argThat(item -> item.getSku().equals("SKU-123") && item.getQuantity() == 2));
	}

	@Test
	void setItemUpdatesQuantityForExistingSku() {
		UUID userId = UUID.randomUUID();
		CartEntity cart = new CartEntity(UUID.randomUUID(),
				new UserEntity(userId, "alice@example.com", "hash"), java.time.Instant.now());
		CartItemEntity item = new CartItemEntity(UUID.randomUUID(), cart, "SKU-123", 1);
		when(users.lockById(userId)).thenReturn(Optional.of(cart.getUser()));
		when(carts.lockByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
		when(items.findByCart_IdAndSku(cart.getId(), "SKU-123")).thenReturn(Optional.of(item));
		when(items.save(item)).thenReturn(item);
		when(items.findAllByCart_IdOrderBySkuAsc(cart.getId())).thenReturn(List.of(item));

		CartView result = cartService.setItem(userId, "SKU-123", 4);

		assertEquals(4, result.items().getFirst().quantity());
	}

	@Test
	void removeItemLocksTheRequestedUsersCartAndDeletesMatchingSku() {
		UUID userId = UUID.randomUUID();
		CartEntity cart = new CartEntity(UUID.randomUUID(),
				new UserEntity(userId, "alice@example.com", "hash"), java.time.Instant.now());
		CartItemEntity item = new CartItemEntity(UUID.randomUUID(), cart, "SKU-123", 1);
		when(users.lockById(userId)).thenReturn(Optional.of(cart.getUser()));
		when(carts.lockByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
		when(items.findByCart_IdAndSku(cart.getId(), "SKU-123")).thenReturn(Optional.of(item));

		cartService.removeItem(userId, "SKU-123");

		verify(users).lockById(userId);
		verify(items).delete(item);
	}

	@Test
	void setItemRejectsNonPositiveQuantity() {
		ApiException exception = assertThrows(ApiException.class,
				() -> cartService.setItem(UUID.randomUUID(), "SKU-123", 0));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
		assertEquals("invalid_quantity", exception.getCode());
	}
}
