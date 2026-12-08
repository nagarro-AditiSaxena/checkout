package com.example.checkout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.example.checkout.cart.CartEntity;
import com.example.checkout.cart.CartItemEntity;
import com.example.checkout.cart.CartItemRepository;
import com.example.checkout.cart.CartRepository;
import com.example.checkout.cart.CartStatus;
import com.example.checkout.checkout.CheckoutService;
import com.example.checkout.checkout.CheckoutSessionRepository;
import com.example.checkout.checkout.CheckoutView;
import com.example.checkout.checkout.OutboxEventRepository;
import com.example.checkout.persistence.UserEntity;
import com.example.checkout.persistence.UserRepository;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "checkout.outbox.publisher.enabled=false")
class CheckoutFlowIntegrationTests {

	@Container
	static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

	@Autowired
	CheckoutService checkoutService;

	@Autowired
	UserRepository users;

	@Autowired
	CartRepository carts;

	@Autowired
	CartItemRepository cartItems;

	@Autowired
	CheckoutSessionRepository sessions;

	@Autowired
	OutboxEventRepository outboxEvents;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	PlatformTransactionManager transactionManager;

	@DynamicPropertySource
	static void configureDatabase(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
		registry.add("security.jwt.secret", () -> "test-only-secret-never-used-outside-tests-123456");
	}

	@Test
	void submitStoresJsonOutboxEventAndRetryReturnsTheSameSession() {
		long sessionsBefore = sessions.count();
		long eventsBefore = outboxEvents.count();
		Fixture fixture = createCartWithItem();

		CheckoutView first = checkoutService.submit(fixture.userId(), fixture.cartId());
		CheckoutView retry = checkoutService.submit(fixture.userId(), fixture.cartId());
		String payload = jdbcTemplate.queryForObject(
				"SELECT payload::text FROM outbox_events WHERE checkout_session_id = ?",
				String.class, first.id());

		assertEquals(first.id(), retry.id());
		assertEquals(sessionsBefore + 1, sessions.count());
		assertEquals(eventsBefore + 1, outboxEvents.count());
		assertTrue(payload.contains(fixture.userId().toString()));
		assertTrue(payload.contains("SKU-123"));
		assertTrue(payload.contains("OrderRequested"));
		assertEquals(CartStatus.SUBMITTED, carts.findById(fixture.cartId()).orElseThrow().getStatus());
	}

	@Test
	void rollbackRemovesCheckoutSnapshotAndOutboxEventTogether() {
		long sessionsBefore = sessions.count();
		long eventsBefore = outboxEvents.count();
		Fixture fixture = createCartWithItem();
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);

		assertThrows(IllegalStateException.class, () -> transaction.execute(status -> {
			checkoutService.submit(fixture.userId(), fixture.cartId());
			throw new IllegalStateException("force rollback after checkout service returns");
		}));

		assertEquals(sessionsBefore, sessions.count());
		assertEquals(eventsBefore, outboxEvents.count());
		assertEquals(CartStatus.ACTIVE, carts.findById(fixture.cartId()).orElseThrow().getStatus());
	}

	private Fixture createCartWithItem() {
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);
		return transaction.execute(status -> {
			UUID userId = UUID.randomUUID();
			UserEntity user = users.saveAndFlush(
					new UserEntity(userId, userId + "@example.com", "test-password-hash"));
			UUID cartId = UUID.randomUUID();
			CartEntity cart = carts.saveAndFlush(new CartEntity(cartId, user, Instant.now()));
			cartItems.saveAndFlush(new CartItemEntity(UUID.randomUUID(), cart, "SKU-123", 2));
			return new Fixture(userId, cartId);
		});
	}

	private record Fixture(UUID userId, UUID cartId) {
	}
}
