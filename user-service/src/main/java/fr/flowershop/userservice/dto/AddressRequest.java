package fr.flowershop.userservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class AddressRequest {
    
    @NotBlank(message = "L'adresse est obligatoire")
    private String address;

    private String addressLine2;

    @NotBlank(message = "Le code postal est obligatoire")
    @Size(min = 4, max = 10, message = "Format de code postal invalide")
    private String postalCode;

    @NotBlank(message = "La ville est obligatoire")
    private String city;

    @NotBlank(message = "Le pays est obligatoire")
    private String country;

    // Getters et Setters
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getAddressLine2() { return addressLine2; }
    public void setAddressLine2(String addressLine2) { this.addressLine2 = addressLine2; }
    public String getPostalCode() { return postalCode; }
    public void setPostalCode(String postalCode) { this.postalCode = postalCode; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getCountry() { return country; }
    public void setCountry(String country) { this.country = country; }
}