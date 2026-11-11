package com.example.inventory;

import com.example.inventory.entity.Category;
import com.example.inventory.entity.Customer;
import com.example.inventory.entity.Product;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

/** Builds entities with ids for unit tests (ids are normally set by the database). */
public final class TestData {

    private TestData() {
    }

    public static Category category(Long id, String name) {
        Category category = new Category(name, name + " description");
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }

    public static Product product(Long id, String name, String price, int stock, Category category) {
        Product product = new Product(name, name + " description", new BigDecimal(price), stock, category);
        ReflectionTestUtils.setField(product, "id", id);
        return product;
    }

    public static Customer customer(Long id, String email) {
        Customer customer = new Customer("Nino", "Beridze", email, "+995555123456");
        ReflectionTestUtils.setField(customer, "id", id);
        return customer;
    }

    /** Smallest valid PNG header + a few bytes; enough for signature checks. */
    public static byte[] pngBytes() {
        return new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
    }

    public static byte[] jpegBytes() {
        return new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};
    }
}
