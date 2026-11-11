package com.example.inventory.repository;

import com.example.inventory.entity.OrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    /** Used to block deleting a product that appears in past orders. */
    boolean existsByProductId(Long productId);
}
