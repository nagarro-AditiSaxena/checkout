package com.example.checkout.checkout;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "checkout_items")
public class CheckoutItemEntity {

	@Id
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "checkout_session_id", nullable = false)
	private CheckoutSessionEntity checkoutSession;

	@Column(nullable = false, length = 100)
	private String sku;

	@Column(nullable = false)
	private int quantity;

	protected CheckoutItemEntity() {
	}

	public CheckoutItemEntity(UUID id, CheckoutSessionEntity checkoutSession, String sku, int quantity) {
		this.id = id;
		this.checkoutSession = checkoutSession;
		this.sku = sku;
		this.quantity = quantity;
	}

	public String getSku() {
		return sku;
	}

	public int getQuantity() {
		return quantity;
	}
}
