package com.prabha.inventory.order.service;

public class InsufficientStockException extends RuntimeException {

	public InsufficientStockException(Long productId, Integer requestedQuantity) {
		super("Insufficient stock for product ID " + productId
				+ ". Requested quantity: " + requestedQuantity);
	}
}
