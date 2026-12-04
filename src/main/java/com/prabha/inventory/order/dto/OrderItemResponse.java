package com.prabha.inventory.order.dto;

import java.math.BigDecimal;

public class OrderItemResponse {

	private final Long productId;
	private final Integer quantity;
	private final BigDecimal unitPrice;
	private final BigDecimal lineTotal;

	public OrderItemResponse(Long productId, Integer quantity, BigDecimal unitPrice, BigDecimal lineTotal) {
		this.productId = productId;
		this.quantity = quantity;
		this.unitPrice = unitPrice;
		this.lineTotal = lineTotal;
	}

	public Long getProductId() {
		return productId;
	}

	public Integer getQuantity() {
		return quantity;
	}

	public BigDecimal getUnitPrice() {
		return unitPrice;
	}

	public BigDecimal getLineTotal() {
		return lineTotal;
	}
}
