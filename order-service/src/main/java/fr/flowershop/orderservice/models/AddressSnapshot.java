package fr.flowershop.orderservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class AddressSnapshot {
    @Column(name = "recipient", nullable = false, length = 200, updatable = false)
    private String recipient;
    @Column(name = "address_line", nullable = false, length = 300, updatable = false)
    private String addressLine;
    @Column(name = "postal_code", nullable = false, length = 20, updatable = false)
    private String postalCode;
    @Column(name = "city", nullable = false, length = 120, updatable = false)
    private String city;
    @Column(name = "country_code", nullable = false, length = 2, updatable = false)
    private String countryCode;

    protected AddressSnapshot() {
    }

    public AddressSnapshot(String recipient, String addressLine, String postalCode, String city, String countryCode) {
        this.recipient = ModelChecks.text(recipient, 200);
        this.addressLine = ModelChecks.text(addressLine, 300);
        this.postalCode = ModelChecks.text(postalCode, 20);
        this.city = ModelChecks.text(city, 120);
        if (countryCode == null || !countryCode.matches("[A-Z]{2}")) {
            throw new IllegalArgumentException("Code pays ISO à deux lettres majuscules requis.");
        }
        this.countryCode = countryCode;
    }

    public String getRecipient() { return recipient; }
    public String getAddressLine() { return addressLine; }
    public String getPostalCode() { return postalCode; }
    public String getCity() { return city; }
    public String getCountryCode() { return countryCode; }
}
