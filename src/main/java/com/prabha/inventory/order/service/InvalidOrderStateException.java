package com.prabha.inventory.order.service;

import com.prabha.inventory.order.entity.OrderStatus;

public class InvalidOrderStateException extends RuntimeException {

	public InvalidOrderStateException(Long orderId, OrderStatus currentStatus, String action) {
		super("Cannot " + action + " order " + orderId + " while it is " + currentStatus);
	}
}
