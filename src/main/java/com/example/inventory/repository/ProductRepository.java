package com.example.inventory.repository;

import com.example.inventory.entity.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long> {

    // ---------- Derived query methods (Spring Data method-name conventions) ----------

    List<Product> findByCategoryId(Long categoryId);

    Page<Product> findByCategoryId(Long categoryId, Pageable pageable);

    Page<Product> findByNameContainingIgnoreCase(String name, Pageable pageable);

    Page<Product> findByStockQuantityLessThanEqual(Integer threshold, Pageable pageable);

    boolean existsByCategoryId(Long categoryId);

    // ---------- Custom JPQL queries ----------

    /**
     * Search products by price range, with optional category and optional
     * name filter. The service always passes a non-null namePattern
     * ("%" when no name filter is wanted) and non-null price bounds, which
     * keeps the query portable between PostgreSQL and H2.
     */
    @Query("""
            SELECT p FROM Product p
            WHERE p.price BETWEEN :minPrice AND :maxPrice
              AND (:categoryId IS NULL OR p.category.id = :categoryId)
              AND LOWER(p.name) LIKE :namePattern
              AND p.stockQuantity >= :minStock
            """)
    Page<Product> search(@Param("minPrice") BigDecimal minPrice,
                         @Param("maxPrice") BigDecimal maxPrice,
                         @Param("categoryId") Long categoryId,
                         @Param("namePattern") String namePattern,
                         @Param("minStock") Integer minStock,
                         Pageable pageable);

    /**
     * Loads the given products and takes a row-level write lock on each
     * (SELECT ... FOR UPDATE). Used during order creation so two concurrent
     * orders for the same product are processed one after the other and the
     * product can never be oversold. Ordering by id makes every transaction
     * lock rows in the same order, which avoids deadlocks.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id IN :ids ORDER BY p.id")
    List<Product> findAllByIdForUpdate(@Param("ids") Collection<Long> ids);
}
