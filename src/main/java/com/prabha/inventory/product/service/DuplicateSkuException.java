package com.prabha.inventory.product.service;

public class DuplicateSkuException extends RuntimeException {

	public DuplicateSkuException(String sku) {
		super("A product with SKU '" + sku + "' already exists");
	}
}
