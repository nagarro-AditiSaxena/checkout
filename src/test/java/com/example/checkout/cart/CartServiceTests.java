package com.example.checkout.cart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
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
import org.springframework.data.domain.PageImpl;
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
	void incrementItemCreatesMissingLineAtOne() {
		UUID userId = UUID.randomUUID();
		CartEntity cart = new CartEntity(UUID.randomUUID(),
				new UserEntity(userId, "alice@example.com", "hash"), java.time.Instant.now());
		when(users.lockById(userId)).thenReturn(Optional.of(cart.getUser()));
		when(carts.lockByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
		when(items.findByCart_IdAndSku(cart.getId(), "SKU-123")).thenReturn(Optional.empty());
		when(items.save(any(CartItemEntity.class))).thenAnswer(call -> call.getArgument(0));
		when(items.findAllByCart_IdOrderBySkuAsc(cart.getId())).thenAnswer(call ->
				List.of(new CartItemEntity(UUID.randomUUID(), cart, "SKU-123", 1)));

		CartView result = cartService.incrementItem(userId, "SKU-123");

		assertEquals(new CartItemView("SKU-123", 1), result.items().getFirst());
		verify(items).save(argThat(item -> item.getSku().equals("SKU-123") && item.getQuantity() == 1));
	}

	@Test
	void incrementItemIncrementsExistingLine() {
		UUID userId = UUID.randomUUID();
		CartEntity cart = new CartEntity(UUID.randomUUID(),
				new UserEntity(userId, "alice@example.com", "hash"), java.time.Instant.now());
		CartItemEntity item = new CartItemEntity(UUID.randomUUID(), cart, "SKU-123", 2);
		when(users.lockById(userId)).thenReturn(Optional.of(cart.getUser()));
		when(carts.lockByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
		when(items.findByCart_IdAndSku(cart.getId(), "SKU-123")).thenReturn(Optional.of(item));
		when(items.save(item)).thenReturn(item);
		when(items.findAllByCart_IdOrderBySkuAsc(cart.getId())).thenReturn(List.of(item));

		CartView result = cartService.incrementItem(userId, "SKU-123");

		assertEquals(3, result.items().getFirst().quantity());
	}

	@Test
	void incrementItemRejectsIntegerOverflow() {
		UUID userId = UUID.randomUUID();
		CartEntity cart = new CartEntity(UUID.randomUUID(),
				new UserEntity(userId, "alice@example.com", "hash"), java.time.Instant.now());
		CartItemEntity item = new CartItemEntity(UUID.randomUUID(), cart, "SKU-123", Integer.MAX_VALUE);
		when(users.lockById(userId)).thenReturn(Optional.of(cart.getUser()));
		when(carts.lockByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
		when(items.findByCart_IdAndSku(cart.getId(), "SKU-123")).thenReturn(Optional.of(item));

		ApiException exception = assertThrows(ApiException.class, () -> cartService.incrementItem(userId, "SKU-123"));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
		assertEquals("invalid_quantity", exception.getCode());
	}

	@Test
	void decrementItemReducesQuantityAndRemovesLineAtOne() {
		UUID userId = UUID.randomUUID();
		CartEntity cart = new CartEntity(UUID.randomUUID(),
				new UserEntity(userId, "alice@example.com", "hash"), java.time.Instant.now());
		CartItemEntity item = new CartItemEntity(UUID.randomUUID(), cart, "SKU-123", 1);
		when(users.lockById(userId)).thenReturn(Optional.of(cart.getUser()));
		when(carts.lockByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
		when(items.findByCart_IdAndSku(cart.getId(), "SKU-123")).thenReturn(Optional.of(item));
		when(items.findAllByCart_IdOrderBySkuAsc(cart.getId())).thenReturn(List.of());

		CartView result = cartService.decrementItem(userId, "SKU-123");

		assertEquals("ACTIVE", result.status());
		assertEquals(List.of(), result.items());
		verify(items).delete(item);
	}

	@Test
	void decrementItemReducesQuantityWhenMoreThanOneRemains() {
		UUID userId = UUID.randomUUID();
		CartEntity cart = new CartEntity(UUID.randomUUID(),
				new UserEntity(userId, "alice@example.com", "hash"), java.time.Instant.now());
		CartItemEntity item = new CartItemEntity(UUID.randomUUID(), cart, "SKU-123", 2);
		when(users.lockById(userId)).thenReturn(Optional.of(cart.getUser()));
		when(carts.lockByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
		when(items.findByCart_IdAndSku(cart.getId(), "SKU-123")).thenReturn(Optional.of(item));
		when(items.save(item)).thenReturn(item);
		when(items.findAllByCart_IdOrderBySkuAsc(cart.getId())).thenReturn(List.of(item));

		CartView result = cartService.decrementItem(userId, "SKU-123");

		assertEquals(1, result.items().getFirst().quantity());
	}

	@Test
	void clearItemsDeletesOnlyLinesFromActiveCart() {
		UUID userId = UUID.randomUUID();
		CartEntity cart = new CartEntity(UUID.randomUUID(),
				new UserEntity(userId, "alice@example.com", "hash"), java.time.Instant.now());
		CartItemEntity item = new CartItemEntity(UUID.randomUUID(), cart, "SKU-123", 2);
		when(users.lockById(userId)).thenReturn(Optional.of(cart.getUser()));
		when(carts.lockByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
		when(items.findAllByCart_IdOrderBySkuAsc(cart.getId())).thenReturn(List.of(item));

		cartService.clearItems(userId);

		verify(items).deleteAll(List.of(item));
		verify(carts).lockByUserIdAndStatus(userId, CartStatus.ACTIVE);
	}

	@Test
	void getCartsReturnsStatusesAndItemsForTheRequestedPage() {
		UUID userId = UUID.randomUUID();
		UserEntity user = new UserEntity(userId, "alice@example.com", "hash");
		CartEntity activeCart = new CartEntity(UUID.randomUUID(), user, java.time.Instant.now());
		CartEntity submittedCart = new CartEntity(UUID.randomUUID(), user, java.time.Instant.now());
		submittedCart.markSubmitted(java.time.Instant.now());
		CartItemEntity activeItem = new CartItemEntity(UUID.randomUUID(), activeCart, "SKU-A", 2);
		CartItemEntity submittedItem = new CartItemEntity(UUID.randomUUID(), submittedCart, "SKU-B", 1);
		when(carts.findAllByUser_IdOrderByUpdatedAtDescIdAsc(any(UUID.class), any()))
				.thenReturn(new PageImpl<>(List.of(activeCart, submittedCart)));
		when(items.findAllByCart_IdInOrderByCart_IdAscSkuAsc(anyList()))
				.thenReturn(List.of(activeItem, submittedItem));

		CartPageView result = cartService.getCarts(userId, 0, 20);

		assertEquals(2, result.totalElements());
		assertEquals("ACTIVE", result.carts().get(0).status());
		assertEquals(new CartItemView("SKU-A", 2), result.carts().get(0).items().getFirst());
		assertEquals("SUBMITTED", result.carts().get(1).status());
		assertEquals(new CartItemView("SKU-B", 1), result.carts().get(1).items().getFirst());
	}

	@Test
	void getCartByIdRejectsCartsOwnedByAnotherUser() {
		UUID userId = UUID.randomUUID();
		UUID cartId = UUID.randomUUID();
		when(carts.findByIdAndUser_Id(cartId, userId)).thenReturn(Optional.empty());

		ApiException exception = assertThrows(ApiException.class, () -> cartService.getCart(userId, cartId));

		assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
		assertEquals("cart_not_found", exception.getCode());
	}

	@Test
	void getCartsRejectsPageSizesAboveTheMaximum() {
		ApiException exception = assertThrows(ApiException.class,
				() -> cartService.getCarts(UUID.randomUUID(), 0, 101));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
		assertEquals("invalid_pagination", exception.getCode());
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
