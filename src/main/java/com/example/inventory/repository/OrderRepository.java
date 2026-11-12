package com.example.inventory.repository;

import com.example.inventory.entity.Order;
import com.example.inventory.entity.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {

    // ---------- Derived query methods ----------

    Page<Order> findByStatus(OrderStatus status, Pageable pageable);

    Page<Order> findByCustomerId(Long customerId, Pageable pageable);

    Page<Order> findByCustomerIdAndStatus(Long customerId, OrderStatus status, Pageable pageable);

    boolean existsByCustomerId(Long customerId);

    /** Loads one order together with its customer, items and products in one query. */
    @EntityGraph(attributePaths = {"customer", "items", "items.product"})
    Optional<Order> findWithDetailsById(Long id);

    // ---------- Custom JPQL queries ----------

    /** Orders whose total is at least :minTotal, e.g. for a "high-value orders" report. */
    @Query("SELECT o FROM Order o WHERE o.totalAmount >= :minTotal")
    Page<Order> findOrdersWithTotalAtLeast(@Param("minTotal") BigDecimal minTotal, Pageable pageable);

    /**
     * Total money a customer has spent, ignoring orders with the excluded
     * status (cancelled). Returns null when there are no matching orders.
     */
    @Query("""
            SELECT SUM(o.totalAmount)
            FROM Order o
            WHERE o.customer.id = :customerId
              AND o.status <> :excludedStatus
            """)
    BigDecimal calculateTotalSpentByCustomer(@Param("customerId") Long customerId,
                                             @Param("excludedStatus") OrderStatus excludedStatus);

    /** Number of orders of a customer, ignoring orders with the excluded status. */
    @Query("""
            SELECT COUNT(o)
            FROM Order o
            WHERE o.customer.id = :customerId
              AND o.status <> :excludedStatus
            """)
    long countOrdersByCustomer(@Param("customerId") Long customerId,
                               @Param("excludedStatus") OrderStatus excludedStatus);

    /**
     * Loads an order and takes a row-level write lock on it (SELECT ... FOR UPDATE).
     * Used before status changes and deletes, so two concurrent "cancel"
     * requests are processed one after the other: the second one sees the
     * order already CANCELLED and is rejected, so stock is restored only once.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") Long id);
}
