package com.prabha.inventory.payment.service;

public class PaymentConflictException extends RuntimeException {

	public PaymentConflictException(String message) {
		super(message);
	}
}
