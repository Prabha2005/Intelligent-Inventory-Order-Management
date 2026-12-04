package com.prabha.inventory.product.service;

public class ProductNotFoundException extends RuntimeException {

	public ProductNotFoundException(Long id) {
		super("Product with ID " + id + " was not found");
	}
}
