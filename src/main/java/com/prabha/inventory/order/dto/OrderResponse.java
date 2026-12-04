package com.prabha.inventory.order.dto;

import com.prabha.inventory.order.entity.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public class OrderResponse {

	private final Long id;
	private final OrderStatus status;
	private final BigDecimal totalAmount;
	private final Instant createdAt;
	private final Instant updatedAt;
	private final List<OrderItemResponse> items;

	public OrderResponse(
			Long id,
			OrderStatus status,
			BigDecimal totalAmount,
			Instant createdAt,
			Instant updatedAt,
			List<OrderItemResponse> items) {
		this.id = id;
		this.status = status;
		this.totalAmount = totalAmount;
		this.createdAt = createdAt;
		this.updatedAt = updatedAt;
		this.items = List.copyOf(items);
	}

	public Long getId() {
		return id;
	}

	public OrderStatus getStatus() {
		return status;
	}

	public BigDecimal getTotalAmount() {
		return totalAmount;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public List<OrderItemResponse> getItems() {
		return items;
	}
}
