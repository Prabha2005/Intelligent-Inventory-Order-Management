package com.prabha.inventory.order.service;

public class DuplicateOrderProductException extends RuntimeException {

	public DuplicateOrderProductException(Long productId) {
		super("Product ID " + productId + " appears more than once in the order");
	}
}
