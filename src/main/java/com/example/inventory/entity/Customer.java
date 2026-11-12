package com.example.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "customers")
public class Customer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    @Column(nullable = false, unique = true, length = 150)
    private String email;

    @Column(length = 30)
    private String phone;

    /**
     * Inverse side of Order.customer. Orders are business records, so they
     * are NOT cascaded or removed with the customer: a customer that has
     * orders cannot be deleted (checked in CustomerService).
     */
    @OneToMany(mappedBy = "customer")
    private List<Order> orders = new ArrayList<>();

    /**
     * Wishlist: products the customer has marked as favourites.
     * A real @ManyToMany (a customer has many favourites, a product is the
     * favourite of many customers), stored in the join table
     * customer_favorite_products. Customer is the owning side, so adding or
     * removing a product here inserts or deletes a join-table row.
     */
    @ManyToMany
    @JoinTable(
            name = "customer_favorite_products",
            joinColumns = @JoinColumn(name = "customer_id"),
            inverseJoinColumns = @JoinColumn(name = "product_id"))
    private Set<Product> favoriteProducts = new LinkedHashSet<>();

    protected Customer() {
        // required by JPA
    }

    public Customer(String firstName, String lastName, String email, String phone) {
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.phone = phone;
    }

    public String getFullName() {
        return firstName + " " + lastName;
    }

    public Long getId() {
        return id;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public List<Order> getOrders() {
        return orders;
    }

    public Set<Product> getFavoriteProducts() {
        return favoriteProducts;
    }

    /** Adds a favourite and keeps both sides in sync. Returns false if it was already a favourite. */
    public boolean addFavoriteProduct(Product product) {
        boolean added = favoriteProducts.add(product);
        if (added) {
            product.getFavoredBy().add(this);
        }
        return added;
    }

    /** Removes a favourite and keeps both sides in sync. Returns false if it was not a favourite. */
    public boolean removeFavoriteProduct(Product product) {
        boolean removed = favoriteProducts.remove(product);
        if (removed) {
            product.getFavoredBy().remove(this);
        }
        return removed;
    }
}
