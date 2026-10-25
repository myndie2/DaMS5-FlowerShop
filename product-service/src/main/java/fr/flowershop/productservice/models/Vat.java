package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "vats")
public class Vat {

    @Id
    @Column(name = "vat_id", nullable = false)
    private UUID vatId;

    @Column(nullable = false, length = 100)
    private String label;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal rate;

    @Column(nullable = false, length = 2)
    private String country;

    // Constructeur utilisé par JPA pour charger les données.
    protected Vat() {
    }

    public Vat(UUID vatId, String label, BigDecimal rate, String country) {
        this.vatId = vatId;
        this.label = label;
        this.rate = rate;
        this.country = country;
    }

    public UUID getVatId() {
        return vatId;
    }

    public String getLabel() {
        return label;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public String getCountry() {
        return country;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public void setRate(BigDecimal rate) {
        this.rate = rate;
    }

    public void setCountry(String country) {
        this.country = country;
    }
}