package com.example.inventory.integration;

import com.example.inventory.entity.Category;
import com.example.inventory.entity.Customer;
import com.example.inventory.entity.Product;
import com.example.inventory.repository.CategoryRepository;
import com.example.inventory.repository.CustomerRepository;
import com.example.inventory.repository.OrderItemRepository;
import com.example.inventory.repository.OrderRepository;
import com.example.inventory.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests of the @ManyToMany relationship
 * (Customer.favoriteProducts <-> Product.favoredBy, join table customer_favorite_products)
 * and of the HTML multipart upload form.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FavoritesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private OrderItemRepository orderItemRepository;

    private Long ninoId;
    private Long giorgiId;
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
        ninoId = customerRepository.save(new Customer("Nino", "Beridze", "nino@example.com", null)).getId();
        giorgiId = customerRepository.save(new Customer("Giorgi", "Kapanadze", "giorgi@example.com", null)).getId();
        walletId = productRepository.save(new Product("Wallet", null, new BigDecimal("45.00"), 5, category)).getId();
        beltId = productRepository.save(new Product("Belt", null, new BigDecimal("39.90"), 2, category)).getId();
    }

    @Test
    void addListAndRemoveFavorites() throws Exception {
        mockMvc.perform(put("/api/customers/{id}/favorites/{pid}", ninoId, walletId)).andExpect(status().isNoContent());
        mockMvc.perform(put("/api/customers/{id}/favorites/{pid}", ninoId, beltId)).andExpect(status().isNoContent());
        // adding the same favourite again is idempotent: still one row
        mockMvc.perform(put("/api/customers/{id}/favorites/{pid}", ninoId, walletId)).andExpect(status().isNoContent());
        assertThat(favoriteRows()).isEqualTo(2);

        mockMvc.perform(get("/api/customers/{id}/favorites", ninoId).param("sortBy", "price").param("direction", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Belt"))
                .andExpect(jsonPath("$.content[1].name").value("Wallet"));

        mockMvc.perform(delete("/api/customers/{id}/favorites/{pid}", ninoId, beltId)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/customers/{id}/favorites", ninoId))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Wallet"));

        // removing something that is not a favourite -> 404
        mockMvc.perform(delete("/api/customers/{id}/favorites/{pid}", ninoId, beltId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(containsString("is not in the favourites")));
    }

    @Test
    void favorites_unknownCustomerOrProduct_return404() throws Exception {
        mockMvc.perform(put("/api/customers/{id}/favorites/{pid}", 999999, walletId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Customer not found with id 999999"));
        mockMvc.perform(put("/api/customers/{id}/favorites/{pid}", ninoId, 999999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Product not found with id 999999"));
        mockMvc.perform(get("/api/customers/{id}/favorites", 999999)).andExpect(status().isNotFound());
    }

    @Test
    void popularProducts_rankedByNumberOfCustomers() throws Exception {
        mockMvc.perform(put("/api/customers/{id}/favorites/{pid}", ninoId, walletId));
        mockMvc.perform(put("/api/customers/{id}/favorites/{pid}", giorgiId, walletId));
        mockMvc.perform(put("/api/customers/{id}/favorites/{pid}", giorgiId, beltId));

        mockMvc.perform(get("/api/products/popular"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].productName").value("Wallet"))
                .andExpect(jsonPath("$.content[0].favoriteCount").value(2))
                .andExpect(jsonPath("$.content[1].productName").value("Belt"))
                .andExpect(jsonPath("$.content[1].favoriteCount").value(1));
    }

    @Test
    void deletingProductOrCustomer_removesTheirJoinTableRows() throws Exception {
        mockMvc.perform(put("/api/customers/{id}/favorites/{pid}", ninoId, walletId));
        mockMvc.perform(put("/api/customers/{id}/favorites/{pid}", giorgiId, walletId));
        mockMvc.perform(put("/api/customers/{id}/favorites/{pid}", giorgiId, beltId));
        assertThat(favoriteRows()).isEqualTo(3);

        // a favourited product can still be deleted; it disappears from every wishlist
        mockMvc.perform(delete("/api/products/{id}", walletId)).andExpect(status().isNoContent());
        assertThat(favoriteRows()).isEqualTo(1);

        // deleting a customer removes their wishlist rows (Customer is the owning side)
        mockMvc.perform(delete("/api/customers/{id}", giorgiId)).andExpect(status().isNoContent());
        assertThat(favoriteRows()).isZero();
        assertThat(productRepository.existsById(beltId)).isTrue();
    }

    @Test
    void uploadForm_isServed_withMultipartEnctype() throws Exception {
        mockMvc.perform(get("/upload.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("enctype=\"multipart/form-data\"")))
                .andExpect(content().string(containsString("name=\"file\"")));
    }

    private int favoriteRows() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM customer_favorite_products", Integer.class);
        return count == null ? 0 : count;
    }
}
