package com.prabha.inventory.payment.service;

public class PaymentNotFoundException extends RuntimeException {

	public PaymentNotFoundException(Long paymentId) {
		super("Payment " + paymentId + " was not found.");
	}
}
