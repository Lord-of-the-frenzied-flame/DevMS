package com.example.inventory.repository;

import com.example.inventory.entity.Category;
import com.example.inventory.entity.Customer;
import com.example.inventory.entity.Order;
import com.example.inventory.entity.OrderItem;
import com.example.inventory.entity.OrderStatus;
import com.example.inventory.entity.Product;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the derived and custom @Query methods against a real (in-memory)
 * database, so the JPQL is actually parsed and executed.
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class RepositoryQueryTest {

    // Test classes may use field injection; production code uses constructor injection only.
    @Autowired
    private TestEntityManager em;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private OrderItemRepository orderItemRepository;

    private Category wallets;
    private Category belts;
    private Product bifold;
    private Product cardHolder;
    private Product dressBelt;
    private Customer nino;

    @BeforeEach
    void setUp() {
        wallets = em.persist(new Category("Wallets", "w"));
        belts = em.persist(new Category("Belts", "b"));
        bifold = em.persist(new Product("Classic Bifold Wallet", null, new BigDecimal("45.00"), 30, wallets));
        cardHolder = em.persist(new Product("Minimalist Card Holder", null, new BigDecimal("25.00"), 0, wallets));
        dressBelt = em.persist(new Product("Brown Dress Belt", null, new BigDecimal("39.90"), 4, belts));
        em.persist(new Product("Black Casual Belt", null, new BigDecimal("35.00"), 15, belts));
        nino = em.persist(new Customer("Nino", "Beridze", "nino@example.com", null));
        em.flush();
    }

    // ------------------------------------------------------------ derived queries

    @Test
    void findByCategoryId_returnsOnlyThatCategory() {
        List<Product> result = productRepository.findByCategoryId(wallets.getId());

        assertThat(result).extracting(Product::getName)
                .containsExactlyInAnyOrder("Classic Bifold Wallet", "Minimalist Card Holder");
    }

    @Test
    void findByNameContainingIgnoreCase_isCaseInsensitiveAndPaged() {
        Page<Product> page = productRepository.findByNameContainingIgnoreCase("BELT", PageRequest.of(0, 1, Sort.by("name")));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getTotalPages()).isEqualTo(2);
        assertThat(page.getContent()).extracting(Product::getName).containsExactly("Black Casual Belt");
    }

    @Test
    void findByStockQuantityLessThanEqual_findsLowStock() {
        Page<Product> page = productRepository.findByStockQuantityLessThanEqual(5, PageRequest.of(0, 10, Sort.by("id")));

        assertThat(page.getContent()).extracting(Product::getName)
                .containsExactly("Minimalist Card Holder", "Brown Dress Belt");
    }

    @Test
    void existsByEmailIgnoreCase_detectsDuplicateEmail() {
        assertThat(customerRepository.existsByEmailIgnoreCase("NINO@example.com")).isTrue();
        assertThat(customerRepository.existsByEmailIgnoreCase("other@example.com")).isFalse();
        assertThat(customerRepository.existsByEmailIgnoreCaseAndIdNot("nino@example.com", nino.getId())).isFalse();
    }

    @Test
    void existsByCategoryId_andCategoryName() {
        assertThat(productRepository.existsByCategoryId(belts.getId())).isTrue();
        assertThat(categoryRepository.existsByNameIgnoreCase("wallets")).isTrue();
    }

    // ------------------------------------------------------------ custom @Query: product search

    @Test
    void search_byPriceRangeAndCategory() {
        Page<Product> page = productRepository.search(new BigDecimal("30"), new BigDecimal("50"),
                wallets.getId(), "%", 0, PageRequest.of(0, 10));

        assertThat(page.getContent()).extracting(Product::getName).containsExactly("Classic Bifold Wallet");
    }

    @Test
    void search_withoutCategory_usesAllCategories_andSortsByPriceDesc() {
        Page<Product> page = productRepository.search(new BigDecimal("30"), new BigDecimal("50"),
                null, "%", 0, PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "price")));

        assertThat(page.getContent()).extracting(Product::getName)
                .containsExactly("Classic Bifold Wallet", "Brown Dress Belt", "Black Casual Belt");
    }

    @Test
    void search_byNamePatternAndInStockOnly() {
        Page<Product> all = productRepository.search(BigDecimal.ZERO, new BigDecimal("1000"),
                null, "%wallet%", 0, PageRequest.of(0, 10));
        Page<Product> inStock = productRepository.search(BigDecimal.ZERO, new BigDecimal("1000"),
                wallets.getId(), "%", 1, PageRequest.of(0, 10));

        assertThat(all.getContent()).extracting(Product::getName).containsExactly("Classic Bifold Wallet");
        assertThat(inStock.getContent()).extracting(Product::getName).containsExactly("Classic Bifold Wallet");
    }

    @Test
    void findAllByIdForUpdate_returnsProductsOrderedById() {
        List<Product> locked = productRepository.findAllByIdForUpdate(Set.of(dressBelt.getId(), bifold.getId()));

        assertThat(locked).extracting(Product::getId).containsExactly(bifold.getId(), dressBelt.getId());
    }

    // ------------------------------------------------------------ custom @Query: orders

    @Test
    void findOrdersWithTotalAtLeast_and_totalSpentPerCustomer() {
        createOrder(nino, bifold, 2, OrderStatus.DELIVERED);   // 90.00
        createOrder(nino, cardHolder, 1, OrderStatus.PENDING);  // 25.00
        createOrder(nino, dressBelt, 3, OrderStatus.CANCELLED); // 119.70 (ignored in spending)
        em.flush();
        em.clear();

        Page<Order> bigOrders = orderRepository.findOrdersWithTotalAtLeast(new BigDecimal("90.00"),
                PageRequest.of(0, 10, Sort.by("totalAmount")));
        assertThat(bigOrders.getContent()).extracting(o -> o.getTotalAmount().toPlainString())
                .containsExactly("90.00", "119.70");

        BigDecimal spent = orderRepository.calculateTotalSpentByCustomer(nino.getId(), OrderStatus.CANCELLED);
        assertThat(spent).isEqualByComparingTo("115.00");
        assertThat(orderRepository.countOrdersByCustomer(nino.getId(), OrderStatus.CANCELLED)).isEqualTo(2);
    }

    @Test
    void calculateTotalSpent_withNoOrders_returnsNull() {
        assertThat(orderRepository.calculateTotalSpentByCustomer(nino.getId(), OrderStatus.CANCELLED)).isNull();
    }

    @Test
    void orderDerivedQueries_andEntityGraph() {
        Order order = createOrder(nino, bifold, 1, OrderStatus.PENDING);
        em.flush();
        em.clear();

        assertThat(orderRepository.findByStatus(OrderStatus.PENDING, PageRequest.of(0, 5)).getTotalElements()).isEqualTo(1);
        assertThat(orderRepository.findByCustomerId(nino.getId(), PageRequest.of(0, 5)).getTotalElements()).isEqualTo(1);
        assertThat(orderRepository.existsByCustomerId(nino.getId())).isTrue();
        assertThat(orderItemRepository.existsByProductId(bifold.getId())).isTrue();
        assertThat(orderItemRepository.existsByProductId(dressBelt.getId())).isFalse();

        Order loaded = orderRepository.findWithDetailsById(order.getId()).orElseThrow();
        assertThat(loaded.getItems()).hasSize(1);
        assertThat(loaded.getItems().get(0).getProduct().getName()).isEqualTo("Classic Bifold Wallet");
    }

    // ------------------------------------------------------------ pagination & sorting

    @Test
    void findAll_paginationMetadataAndSorting() {
        Page<Product> first = productRepository.findAll(PageRequest.of(0, 3, Sort.by(Sort.Direction.ASC, "price")));
        Page<Product> second = productRepository.findAll(PageRequest.of(1, 3, Sort.by(Sort.Direction.ASC, "price")));

        assertThat(first.getTotalElements()).isEqualTo(4);
        assertThat(first.getTotalPages()).isEqualTo(2);
        assertThat(first.isLast()).isFalse();
        assertThat(first.getContent()).extracting(p -> p.getPrice().toPlainString())
                .containsExactly("25.00", "35.00", "39.90");
        assertThat(second.isLast()).isTrue();
        assertThat(second.getContent()).extracting(Product::getName).containsExactly("Classic Bifold Wallet");
    }

    private Order createOrder(Customer customer, Product product, int quantity, OrderStatus status) {
        Order order = new Order(customer, LocalDateTime.now());
        OrderItem item = new OrderItem(product, quantity, product.getPrice());
        order.addItem(item);
        order.setTotalAmount(item.getLineTotal());
        order.setStatus(status);
        return em.persist(order);
    }

    // ------------------------------------------------------------ @ManyToMany (favourites)

    @Test
    void manyToMany_joinTableRowsAreWrittenAndQueriedBothWays() {
        Customer giorgi = em.persist(new Customer("Giorgi", "Kapanadze", "giorgi@example.com", null));
        nino.addFavoriteProduct(bifold);
        nino.addFavoriteProduct(dressBelt);
        giorgi.addFavoriteProduct(bifold);
        em.flush();
        em.clear();

        // derived query across the join table, paged + sorted
        Page<Product> ninoFavorites = productRepository.findByFavoredById(
                nino.getId(), PageRequest.of(0, 10, Sort.by("price").descending()));
        assertThat(ninoFavorites.getContent()).extracting(Product::getName)
                .containsExactly("Classic Bifold Wallet", "Brown Dress Belt");
        assertThat(ninoFavorites.getTotalElements()).isEqualTo(2);

        // inverse side is loaded from the same join table
        Product reloaded = em.find(Product.class, bifold.getId());
        assertThat(reloaded.getFavoredBy()).extracting(Customer::getEmail)
                .containsExactlyInAnyOrder("nino@example.com", "giorgi@example.com");
    }

    @Test
    void findMostFavorited_countsCustomersPerProduct_mostPopularFirst() {
        Customer giorgi = em.persist(new Customer("Giorgi", "Kapanadze", "giorgi@example.com", null));
        nino.addFavoriteProduct(bifold);
        nino.addFavoriteProduct(dressBelt);
        giorgi.addFavoriteProduct(bifold);
        em.flush();

        Page<com.example.inventory.dto.response.PopularProductResponse> page =
                productRepository.findMostFavorited(PageRequest.of(0, 10));

        assertThat(page.getContent()).extracting(r -> r.productName() + "=" + r.favoriteCount())
                .containsExactly("Classic Bifold Wallet=2", "Brown Dress Belt=1");
        assertThat(page.getTotalElements()).isEqualTo(2);
    }
}
