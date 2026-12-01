package com.example.checkout.checkout;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.checkout.api.ApiException;
import com.example.checkout.cart.CartEntity;
import com.example.checkout.cart.CartItemEntity;
import com.example.checkout.cart.CartItemRepository;
import com.example.checkout.cart.CartRepository;
import com.example.checkout.cart.CartStatus;
import com.example.checkout.persistence.UserEntity;
import com.example.checkout.persistence.UserRepository;

@Service
public class CheckoutService {

	private static final String EVENT_TYPE = "CheckoutSessionSubmitted";
	private static final int EVENT_VERSION = 1;

	private final CheckoutSessionRepository sessions;
	private final CheckoutItemRepository checkoutItems;
	private final OutboxEventRepository outboxEvents;
	private final CartRepository carts;
	private final CartItemRepository cartItems;
	private final UserRepository users;

	public CheckoutService(CheckoutSessionRepository sessions, CheckoutItemRepository checkoutItems,
			OutboxEventRepository outboxEvents, CartRepository carts, CartItemRepository cartItems,
			UserRepository users) {
		this.sessions = sessions;
		this.checkoutItems = checkoutItems;
		this.outboxEvents = outboxEvents;
		this.carts = carts;
		this.cartItems = cartItems;
		this.users = users;
	}

	@Transactional
	public CheckoutView submit(UUID userId, UUID cartId) {
		UserEntity user = users.lockById(userId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "User was not found."));
		CartEntity cart = carts.lockByIdAndUserId(cartId, userId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "cart_not_found", "Cart was not found."));

		var existing = sessions.findBySourceCart_IdAndUser_Id(cartId, userId);
		if (existing.isPresent()) {
			return view(existing.get());
		}
		if (cart.getStatus() != CartStatus.ACTIVE) {
			throw new ApiException(HttpStatus.CONFLICT, "cart_not_active", "Cart cannot be submitted.");
		}

		List<CartItemEntity> items = cartItems.findAllByCart_IdOrderBySkuAsc(cartId);
		if (items.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "empty_cart", "Cart has no items.");
		}

		Instant now = Instant.now();
		CheckoutSessionEntity session = sessions.saveAndFlush(
				new CheckoutSessionEntity(UUID.randomUUID(), user, cart, now));
		List<CheckoutItemEntity> snapshot = items.stream()
				.map(item -> new CheckoutItemEntity(UUID.randomUUID(), session, item.getSku(), item.getQuantity()))
				.toList();
		checkoutItems.saveAll(snapshot);
		cart.markSubmitted(now);

		UUID eventId = UUID.randomUUID();
		CheckoutSessionSubmitted payload = new CheckoutSessionSubmitted(eventId, EVENT_TYPE, EVENT_VERSION,
				now.toString(), session.getId(), userId,
				items.stream().map(item -> new CheckoutSessionSubmitted.CheckoutEventItem(item.getSku(), item.getQuantity()))
						.toList());
		outboxEvents.save(new OutboxEventEntity(eventId, EVENT_TYPE, EVENT_VERSION, session.getId(), payload, now));

		return view(session, snapshot);
	}

	@Transactional(readOnly = true)
	public CheckoutView getCheckout(UUID userId, UUID checkoutId) {
		return sessions.findByIdAndUser_Id(checkoutId, userId)
				.map(this::view)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "checkout_not_found", "Checkout was not found."));
	}

	private CheckoutView view(CheckoutSessionEntity session) {
		return view(session, checkoutItems.findAllByCheckoutSession_IdOrderBySkuAsc(session.getId()));
	}

	private CheckoutView view(CheckoutSessionEntity session, List<CheckoutItemEntity> items) {
		List<CheckoutItemView> itemViews = items.stream()
				.map(item -> new CheckoutItemView(item.getSku(), item.getQuantity()))
				.toList();
		return new CheckoutView(session.getId(), session.getSourceCartId(), session.getStatus().name(),
				session.getCreatedAt(), itemViews);
	}
}
