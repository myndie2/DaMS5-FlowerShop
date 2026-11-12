package fr.flowershop.userservice.models;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
public class Address {
    @Id
    @GeneratedValue
    private UUID addressId;

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String address;

    private String addressLine2;

    @Column(nullable = false)
    private String postalCode;

    @Column(nullable = false)
    private String city;

    @Column(nullable = false)
    private String country;

    // Getters and Setters
}