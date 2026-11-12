package com.example.inventory.integration;

import com.example.inventory.dto.request.OrderItemRequest;
import com.example.inventory.dto.request.OrderRequest;
import com.example.inventory.entity.Category;
import com.example.inventory.entity.Customer;
import com.example.inventory.entity.Order;
import com.example.inventory.entity.Product;
import com.example.inventory.exception.BusinessException;
import com.example.inventory.repository.CategoryRepository;
import com.example.inventory.repository.CustomerRepository;
import com.example.inventory.repository.OrderItemRepository;
import com.example.inventory.repository.OrderRepository;
import com.example.inventory.repository.ProductRepository;
import com.example.inventory.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests through HTTP, service, repositories and a real
 * (in-memory) database. Not @Transactional on purpose: each request
 * commits or rolls back exactly like in production.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
    @Autowired
    private OrderService orderService;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private OrderItemRepository orderItemRepository;
    @Autowired
    private ProductRepository productRepository;

    /** Spy so one test can make the final save fail and prove the rollback. */
    @SpyBean
    private OrderRepository orderRepository;

    private Long customerId;
    private Long walletId;
    private Long beltId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM customer_favorite_products");
        orderItemRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        customerRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();

        Category category = categoryRepository.save(new Category("Wallets", null));
        customerId = customerRepository.save(new Customer("Nino", "Beridze", "nino@example.com", null)).getId();
        walletId = productRepository.save(new Product("Wallet", null, new BigDecimal("45.00"), 5, category)).getId();
        beltId = productRepository.save(new Product("Belt", null, new BigDecimal("39.90"), 2, category)).getId();
    }

    @Test
    void createOrder_validOrder_returns201_andDeductsStock() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": %d, "items": [
                                   {"productId": %d, "quantity": 2},
                                   {"productId": %d, "quantity": 1}]}""".formatted(customerId, walletId, beltId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.totalAmount").value(129.90))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.customerName").value("Nino Beridze"));

        assertThat(stockOf(walletId)).isEqualTo(3);
        assertThat(stockOf(beltId)).isEqualTo(1);
        assertThat(orderRepository.count()).isEqualTo(1);
    }

    @Test
    void createOrder_insufficientStock_returns409_andChangesNothing() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId": %d, "items": [
                                   {"productId": %d, "quantity": 1},
                                   {"productId": %d, "quantity": 5}]}""".formatted(customerId, walletId, beltId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Insufficient stock")));

        assertThat(stockOf(walletId)).isEqualTo(5);
        assertThat(stockOf(beltId)).isEqualTo(2);
        assertThat(orderRepository.count()).isZero();
    }

    @Test
    void createOrder_emptyItems_returns400() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\": %d, \"items\": []}".formatted(customerId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("items"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("Order must contain at least one product"));
    }

    @Test
    void createOrder_quantityZero_returns400() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\": %d, \"items\": [{\"productId\": %d, \"quantity\": 0}]}"
                                .formatted(customerId, walletId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("items[0].quantity"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("Quantity must be at least 1"));
    }

    @Test
    void createOrder_failureAfterStockDeduction_rollsBackEverything() {
        // Stock is deducted on the entities BEFORE orderRepository.save(...) is called.
        // Making save() fail proves the whole transaction (including stock) is rolled back.
        // (@SpyBean is reset automatically after each test.)
        doThrow(new DataAccessResourceFailureException("Simulated database failure"))
                .when(orderRepository).save(any(Order.class));

        assertThatThrownBy(() -> orderService.createOrder(new OrderRequest(customerId, List.of(
                new OrderItemRequest(walletId, 2),
                new OrderItemRequest(beltId, 1)))))
                .isInstanceOf(DataAccessResourceFailureException.class)
                .hasMessage("Simulated database failure");

        assertThat(stockOf(walletId)).isEqualTo(5);
        assertThat(stockOf(beltId)).isEqualTo(2);
        assertThat(orderRepository.count()).isZero();
        assertThat(orderItemRepository.count()).isZero();
    }

    @Test
    void cancelOrder_restoresStockExactlyOnce() throws Exception {
        Long orderId = orderService.createOrder(new OrderRequest(customerId,
                List.of(new OrderItemRequest(walletId, 3)))).id();
        assertThat(stockOf(walletId)).isEqualTo(2);

        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CANCELLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(stockOf(walletId)).isEqualTo(5);

        // second cancel is rejected -> no double restock
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CANCELLED\"}"))
                .andExpect(status().isConflict());
        assertThat(stockOf(walletId)).isEqualTo(5);

        // deleting a cancelled order does not restock again either
        mockMvc.perform(delete("/api/orders/" + orderId)).andExpect(status().isNoContent());
        assertThat(stockOf(walletId)).isEqualTo(5);
    }

    @Test
    void deletePendingOrder_restoresStock() throws Exception {
        Long orderId = orderService.createOrder(new OrderRequest(customerId,
                List.of(new OrderItemRequest(beltId, 2)))).id();
        assertThat(stockOf(beltId)).isZero();

        mockMvc.perform(delete("/api/orders/" + orderId)).andExpect(status().isNoContent());

        assertThat(stockOf(beltId)).isEqualTo(2);
        assertThat(orderRepository.existsById(orderId)).isFalse();
    }

    @Test
    void statusFlow_andInvalidEnumValue() throws Exception {
        Long orderId = orderService.createOrder(new OrderRequest(customerId,
                List.of(new OrderItemRequest(walletId, 1)))).id();

        for (String next : List.of("CONFIRMED", "SHIPPED", "DELIVERED")) {
            mockMvc.perform(put("/api/orders/" + orderId + "/status")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\": \"" + next + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value(next));
        }
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"FLYING\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete("/api/orders/" + orderId)).andExpect(status().isConflict());
    }

    @Test
    void getOrder_and_customerSpending() throws Exception {
        Long orderId = orderService.createOrder(new OrderRequest(customerId,
                List.of(new OrderItemRequest(walletId, 2)))).id();

        mockMvc.perform(get("/api/orders/" + orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].productName").value("Wallet"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(45.00))
                .andExpect(jsonPath("$.items[0].lineTotal").value(90.00));

        mockMvc.perform(get("/api/customers/" + customerId + "/spending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderCount").value(1))
                .andExpect(jsonPath("$.totalSpent").value(90.00));

        mockMvc.perform(get("/api/orders/high-value").param("minTotal", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/orders/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Order not found with id 999999"));
    }

    @Test
    void concurrentOrders_neverOversell() throws Exception {
        int threads = 10; // wallet stock is 5
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        try {
            Callable<Void> task = () -> {
                start.await();
                try {
                    orderService.createOrder(new OrderRequest(customerId, List.of(new OrderItemRequest(walletId, 1))));
                    succeeded.incrementAndGet();
                } catch (BusinessException | ConcurrencyFailureException e) {
                    // "insufficient stock" or a lock conflict: the order is refused, nothing is sold
                    rejected.incrementAndGet();
                }
                return null;
            };
            List<Future<Void>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(task));
            }
            start.countDown();
            for (Future<Void> f : futures) {
                f.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        // Every request finished, never more than the 5 available units were sold,
        // and the stock in the database matches exactly what was sold.
        assertThat(succeeded.get() + rejected.get()).isEqualTo(threads);
        assertThat(succeeded.get()).isBetween(1, 5);
        assertThat(stockOf(walletId)).isEqualTo(5 - succeeded.get());
        assertThat(orderRepository.count()).isEqualTo(succeeded.get());
    }

    @Test
    void concurrentCancels_restoreStockOnlyOnce() throws Exception {
        Long orderId = orderService.createOrder(new OrderRequest(customerId,
                List.of(new OrderItemRequest(walletId, 3)))).id();
        assertThat(stockOf(walletId)).isEqualTo(2);

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger cancelled = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        try {
            List<Future<Void>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        orderService.updateStatus(orderId, com.example.inventory.entity.OrderStatus.CANCELLED);
                        cancelled.incrementAndGet();
                    } catch (BusinessException | ConcurrencyFailureException e) {
                        rejected.incrementAndGet(); // "already CANCELLED" or lock conflict
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<Void> f : futures) {
                f.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        // exactly one cancellation wins; the 3 units are put back once, not 8 times
        assertThat(cancelled.get()).isEqualTo(1);
        assertThat(rejected.get()).isEqualTo(threads - 1);
        assertThat(stockOf(walletId)).isEqualTo(5);
    }

    private int stockOf(Long productId) {
        return productRepository.findById(productId).map(Product::getStockQuantity).orElseThrow();
    }
}
