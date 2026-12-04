package com.prabha.inventory.order.service;

public class InactiveProductException extends RuntimeException {

	public InactiveProductException(Long productId) {
		super("Product with ID " + productId + " is inactive");
	}
}
