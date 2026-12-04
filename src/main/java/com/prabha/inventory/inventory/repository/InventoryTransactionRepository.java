package com.prabha.inventory.inventory.repository;

import com.prabha.inventory.inventory.entity.InventoryTransaction;
import org.springframework.data.repository.Repository;

import java.util.List;

public interface InventoryTransactionRepository extends Repository<InventoryTransaction, Long> {

	<S extends InventoryTransaction> S save(S transaction);

	List<InventoryTransaction> findAllByProduct_IdOrderByCreatedAtDescIdDesc(Long productId);
}
