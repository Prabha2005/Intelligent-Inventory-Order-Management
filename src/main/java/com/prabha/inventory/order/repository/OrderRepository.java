package com.prabha.inventory.order.repository;

import com.prabha.inventory.order.entity.Order;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

	@EntityGraph(attributePaths = {"items", "items.product"})
	@Override
	List<Order> findAll();

	@EntityGraph(attributePaths = {"items", "items.product"})
	Optional<Order> findWithItemsById(Long id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select customerOrder from Order customerOrder where customerOrder.id = :orderId")
	Optional<Order> findByIdForUpdate(@Param("orderId") Long orderId);
}
