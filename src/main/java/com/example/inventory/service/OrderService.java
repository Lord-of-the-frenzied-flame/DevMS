package com.example.inventory.service;

import com.example.inventory.dto.request.OrderItemRequest;
import com.example.inventory.dto.request.OrderRequest;
import com.example.inventory.dto.request.PageParams;
import com.example.inventory.dto.response.OrderResponse;
import com.example.inventory.dto.response.PageResponse;
import com.example.inventory.entity.Customer;
import com.example.inventory.entity.Order;
import com.example.inventory.entity.OrderItem;
import com.example.inventory.entity.OrderStatus;
import com.example.inventory.entity.Product;
import com.example.inventory.exception.BadRequestException;
import com.example.inventory.exception.BusinessException;
import com.example.inventory.exception.ResourceNotFoundException;
import com.example.inventory.repository.CustomerRepository;
import com.example.inventory.repository.OrderRepository;
import com.example.inventory.repository.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.example.inventory.util.PageableFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Order processing and the stock changes that go with it.
 *
 * Stock rules:
 * - Creating an order deducts stock (all-or-nothing, inside one transaction).
 * - Cancelling an order (PENDING/CONFIRMED -> CANCELLED) restores stock exactly once;
 *   CANCELLED is a final status, so an order can never be restocked twice.
 * - Deleting a PENDING or CONFIRMED order restores stock first; deleting a CANCELLED
 *   order does not (stock was already restored). SHIPPED/DELIVERED orders cannot be deleted.
 */
@Service
public class OrderService {

    public static final Set<String> SORTABLE_FIELDS = Set.of("id", "orderDate", "totalAmount", "status");

    private static final Set<OrderStatus> STOCK_HELD_STATUSES = EnumSet.of(OrderStatus.PENDING, OrderStatus.CONFIRMED);

    private final OrderRepository orderRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final Clock clock;

    public OrderService(OrderRepository orderRepository,
                        CustomerRepository customerRepository,
                        ProductRepository productRepository,
                        Clock clock) {
        this.orderRepository = orderRepository;
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
        this.clock = clock;
    }

    // ------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public PageResponse<OrderResponse> getOrders(PageParams pageParams, OrderStatus status, Long customerId) {
        Pageable pageable = PageableFactory.create(pageParams, SORTABLE_FIELDS);
        Page<Order> page;
        if (customerId != null && status != null) {
            page = orderRepository.findByCustomerIdAndStatus(customerId, status, pageable);
        } else if (customerId != null) {
            page = orderRepository.findByCustomerId(customerId, pageable);
        } else if (status != null) {
            page = orderRepository.findByStatus(status, pageable);
        } else {
            page = orderRepository.findAll(pageable);
        }
        return PageResponse.from(page, OrderResponse::from);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(Long id) {
        Order order = orderRepository.findWithDetailsById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order", id));
        return OrderResponse.from(order);
    }

    /** Orders with totalAmount >= minTotal (custom @Query). */
    @Transactional(readOnly = true)
    public PageResponse<OrderResponse> getOrdersWithTotalAtLeast(BigDecimal minTotal, PageParams pageParams) {
        if (minTotal == null || minTotal.signum() < 0) {
            throw new BadRequestException("minTotal must be zero or greater");
        }
        Pageable pageable = PageableFactory.create(pageParams, SORTABLE_FIELDS);
        return PageResponse.from(orderRepository.findOrdersWithTotalAtLeast(minTotal, pageable), OrderResponse::from);
    }

    // ------------------------------------------------------------ create

    /**
     * Places an order atomically. Any exception rolls back every change,
     * including stock already deducted for earlier items.
     */
    @Transactional
    public OrderResponse createOrder(OrderRequest request) {
        // 1. customer must exist
        Customer customer = customerRepository.findById(request.customerId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer", request.customerId()));

        // the same product listed twice is merged into one line
        Map<Long, Integer> quantities = mergeQuantities(request.items());

        // 2. products must exist; rows are locked (SELECT ... FOR UPDATE) until commit,
        //    so concurrent orders for the same product wait for each other -> no overselling
        Map<Long, Product> products = productRepository.findAllByIdForUpdate(quantities.keySet()).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        List<Long> missing = quantities.keySet().stream().filter(id -> !products.containsKey(id)).toList();
        if (!missing.isEmpty()) {
            throw new ResourceNotFoundException("Product(s) not found with id " + missing);
        }

        // 3. every product must have enough stock (all problems reported at once)
        List<String> shortages = new ArrayList<>();
        quantities.forEach((productId, quantity) -> {
            Product product = products.get(productId);
            if (product.getStockQuantity() < quantity) {
                shortages.add("'" + product.getName() + "' (id " + productId + "): requested "
                        + quantity + ", available " + product.getStockQuantity());
            }
        });
        if (!shortages.isEmpty()) {
            throw new BusinessException("Insufficient stock for " + String.join("; ", shortages));
        }

        // 4-6. build order + items, compute total with BigDecimal, deduct stock
        Order order = new Order(customer, LocalDateTime.now(clock));
        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
            Product product = products.get(entry.getKey());
            int quantity = entry.getValue();
            OrderItem item = new OrderItem(product, quantity, product.getPrice());
            order.addItem(item);
            total = total.add(item.getLineTotal());
            product.decreaseStock(quantity);
        }
        order.setTotalAmount(total.setScale(2, RoundingMode.HALF_UP));

        // 7. save the order; items are saved by cascade, product changes by dirty checking
        Order saved = orderRepository.save(order);
        return OrderResponse.from(saved);
    }

    // ------------------------------------------------------------ status

    @Transactional
    public OrderResponse updateStatus(Long id, OrderStatus newStatus) {
        Order order = findOrderForUpdate(id);
        OrderStatus current = order.getStatus();
        if (current == newStatus) {
            throw new BusinessException("Order " + id + " is already " + current);
        }
        if (!current.canTransitionTo(newStatus)) {
            throw new BusinessException("Cannot change order " + id + " from " + current + " to " + newStatus
                    + ". Allowed: " + current.allowedNextStatuses());
        }
        if (newStatus == OrderStatus.CANCELLED) {
            restoreStock(order);
        }
        order.setStatus(newStatus);
        return OrderResponse.from(order);
    }

    // ------------------------------------------------------------ delete

    @Transactional
    public void deleteOrder(Long id) {
        Order order = findOrderForUpdate(id);
        OrderStatus status = order.getStatus();
        if (status == OrderStatus.SHIPPED || status == OrderStatus.DELIVERED) {
            throw new BusinessException("Order " + id + " is " + status + " and cannot be deleted");
        }
        if (STOCK_HELD_STATUSES.contains(status)) {
            restoreStock(order);
        }
        orderRepository.delete(order);
    }

    // ------------------------------------------------------------ helpers

    /** Loads the order with a row lock, so concurrent status changes cannot both restock it. */
    private Order findOrderForUpdate(Long id) {
        return orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order", id));
    }

    /** Puts the order's quantities back into stock, locking the product rows first. */
    private void restoreStock(Order order) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (OrderItem item : order.getItems()) {
            quantities.merge(item.getProduct().getId(), item.getQuantity(), Integer::sum);
        }
        Map<Long, Product> products = productRepository.findAllByIdForUpdate(quantities.keySet()).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        quantities.forEach((productId, quantity) -> {
            Product product = products.get(productId);
            if (product != null) {
                product.increaseStock(quantity);
            }
        });
    }

    private static Map<Long, Integer> mergeQuantities(List<OrderItemRequest> items) {
        if (items == null || items.isEmpty()) {
            throw new BadRequestException("Order must contain at least one product");
        }
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (OrderItemRequest item : items) {
            quantities.merge(item.productId(), item.quantity(), Math::addExact);
        }
        return quantities;
    }
}
