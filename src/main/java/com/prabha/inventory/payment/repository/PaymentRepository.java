package com.prabha.inventory.payment.repository;

import com.prabha.inventory.payment.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

	Optional<Payment> findByOrder_Id(Long orderId);

	Optional<Payment> findByIdempotencyKey(String idempotencyKey);
}
