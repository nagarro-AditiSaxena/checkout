package com.example.checkout.checkout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.example.checkout.api.ApiException;
import com.example.checkout.cart.CartEntity;
import com.example.checkout.cart.CartItemEntity;
import com.example.checkout.cart.CartItemRepository;
import com.example.checkout.cart.CartRepository;
import com.example.checkout.cart.CartStatus;
import com.example.checkout.persistence.UserEntity;
import com.example.checkout.persistence.UserRepository;

class CheckoutServiceTests {

	private final CheckoutSessionRepository sessions = mock(CheckoutSessionRepository.class);
	private final CheckoutItemRepository checkoutItems = mock(CheckoutItemRepository.class);
	private final OutboxEventRepository outboxEvents = mock(OutboxEventRepository.class);
	private final CartRepository carts = mock(CartRepository.class);
	private final CartItemRepository cartItems = mock(CartItemRepository.class);
	private final UserRepository users = mock(UserRepository.class);
	private final CheckoutService checkoutService = new CheckoutService(
			sessions, checkoutItems, outboxEvents, carts, cartItems, users);

	@Test
	void submitSavesSnapshotAndVersionedOutboxEvent() {
		UUID userId = UUID.randomUUID();
		UUID cartId = UUID.randomUUID();
		UserEntity user = new UserEntity(userId, "alice@example.com", "hash");
		CartEntity cart = new CartEntity(cartId, user, Instant.now());
		List<CartItemEntity> items = List.of(new CartItemEntity(UUID.randomUUID(), cart, "SKU-123", 2));
		when(users.lockById(userId)).thenReturn(Optional.of(user));
		when(carts.lockByIdAndUserId(cartId, userId)).thenReturn(Optional.of(cart));
		when(sessions.findBySourceCart_IdAndUser_Id(cartId, userId)).thenReturn(Optional.empty());
		when(cartItems.findAllByCart_IdOrderBySkuAsc(cartId)).thenReturn(items);
		when(sessions.saveAndFlush(any(CheckoutSessionEntity.class))).thenAnswer(call -> call.getArgument(0));
		when(checkoutItems.saveAll(anyList())).thenAnswer(call -> call.getArgument(0));
		when(outboxEvents.save(any(OutboxEventEntity.class))).thenAnswer(call -> call.getArgument(0));

		CheckoutView result = checkoutService.submit(userId, cartId);

		assertEquals(cartId, result.sourceCartId());
		assertEquals("SUBMITTED", result.status());
		assertEquals(List.of(new CheckoutItemView("SKU-123", 2)), result.items());
		assertEquals(CartStatus.SUBMITTED, cart.getStatus());
		verify(outboxEvents).save(org.mockito.ArgumentMatchers.argThat(event ->
				event.getEventType().equals("CheckoutSessionSubmitted")
						&& event.getSchemaVersion() == 1
						&& event.getStatus().equals("PENDING")
						&& event.getPayload().customerId().equals(userId)
						&& event.getPayload().items().equals(List.of(
								new CheckoutSessionSubmitted.CheckoutEventItem("SKU-123", 2)))));
	}

	@Test
	void submitRetryReturnsExistingSessionWithoutSavingAnotherEvent() {
		UUID userId = UUID.randomUUID();
		UUID cartId = UUID.randomUUID();
		UserEntity user = new UserEntity(userId, "alice@example.com", "hash");
		CartEntity cart = new CartEntity(cartId, user, Instant.now());
		cart.markSubmitted(Instant.now());
		CheckoutSessionEntity existing = new CheckoutSessionEntity(UUID.randomUUID(), user, cart, Instant.now());
		when(users.lockById(userId)).thenReturn(Optional.of(user));
		when(carts.lockByIdAndUserId(cartId, userId)).thenReturn(Optional.of(cart));
		when(sessions.findBySourceCart_IdAndUser_Id(cartId, userId)).thenReturn(Optional.of(existing));
		when(checkoutItems.findAllByCheckoutSession_IdOrderBySkuAsc(existing.getId()))
				.thenReturn(List.of(new CheckoutItemEntity(UUID.randomUUID(), existing, "SKU-123", 2)));

		CheckoutView result = checkoutService.submit(userId, cartId);

		assertEquals(existing.getId(), result.id());
		assertEquals("SKU-123", result.items().getFirst().sku());
		verify(sessions, never()).saveAndFlush(any(CheckoutSessionEntity.class));
		verify(outboxEvents, never()).save(any(OutboxEventEntity.class));
	}

	@Test
	void submitRejectsAnotherUsersCartWithoutLookingUpItsSession() {
		UUID userId = UUID.randomUUID();
		UUID cartId = UUID.randomUUID();
		when(users.lockById(userId)).thenReturn(Optional.of(new UserEntity(userId, "alice@example.com", "hash")));
		when(carts.lockByIdAndUserId(cartId, userId)).thenReturn(Optional.empty());

		ApiException exception = assertThrows(ApiException.class, () -> checkoutService.submit(userId, cartId));

		assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
		assertEquals("cart_not_found", exception.getCode());
		verify(sessions, never()).findBySourceCart_IdAndUser_Id(cartId, userId);
	}

	@Test
	void submitRejectsEmptyCart() {
		UUID userId = UUID.randomUUID();
		UUID cartId = UUID.randomUUID();
		UserEntity user = new UserEntity(userId, "alice@example.com", "hash");
		CartEntity cart = new CartEntity(cartId, user, Instant.now());
		when(users.lockById(userId)).thenReturn(Optional.of(user));
		when(carts.lockByIdAndUserId(cartId, userId)).thenReturn(Optional.of(cart));
		when(sessions.findBySourceCart_IdAndUser_Id(cartId, userId)).thenReturn(Optional.empty());
		when(cartItems.findAllByCart_IdOrderBySkuAsc(cartId)).thenReturn(List.of());

		ApiException exception = assertThrows(ApiException.class, () -> checkoutService.submit(userId, cartId));

		assertEquals(HttpStatus.CONFLICT, exception.getStatus());
		assertEquals("empty_cart", exception.getCode());
		verify(outboxEvents, never()).save(any(OutboxEventEntity.class));
	}
}
