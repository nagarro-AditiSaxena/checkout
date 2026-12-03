package com.example.checkout.cart;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "cart_items")
public class CartItemEntity {

	@Id
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "cart_id", nullable = false)
	private CartEntity cart;

	@Column(nullable = false, length = 100)
	private String sku;

	@Column(nullable = false)
	private int quantity;

	protected CartItemEntity() {
	}

	public CartItemEntity(UUID id, CartEntity cart, String sku, int quantity) {
		this.id = id;
		this.cart = cart;
		this.sku = sku;
		this.quantity = quantity;
	}

	public String getSku() {
		return sku;
	}

	public CartEntity getCart() {
		return cart;
	}

	public int getQuantity() {
		return quantity;
	}

	public void setQuantity(int quantity) {
		this.quantity = quantity;
	}
}
