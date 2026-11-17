package fr.flowershop.cartservice.models;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "carts")
public class Cart {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "cart_id", nullable = false)
    private UUID cartId;

    @Column(name = "user_subject", nullable = false, unique = true, length = 255)
    private String userSubject;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Column(name = "promotion_code", length = 50)
    private String promotionCode;

    @Column(name = "anonymous_expires_at")
    private OffsetDateTime anonymousExpiresAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @OneToMany(mappedBy = "cart", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<CartItem> items = new ArrayList<>();

    protected Cart() {
    }

    public Cart(String userSubject) {
        this.userSubject = userSubject;
        this.createdAt = OffsetDateTime.now();
        this.updatedAt = this.createdAt;
    }

    public static Cart anonymous(String ownerKey, OffsetDateTime expiresAt) {
        Cart cart = new Cart(ownerKey);
        cart.anonymousExpiresAt = expiresAt;
        return cart;
    }

    public UUID getCartId() {
        return cartId;
    }

    public String getUserSubject() {
        return userSubject;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public long getVersion() {
        return version;
    }

    public String getPromotionCode() {
        return promotionCode;
    }

    public OffsetDateTime getAnonymousExpiresAt() {
        return anonymousExpiresAt;
    }

    public List<CartItem> getItems() {
        return items;
    }

    public void touch() {
        updatedAt = OffsetDateTime.now();
    }

    public void addItem(CartItem item) {
        items.add(item);
        item.setCart(this);
        touch();
    }

    public void removeItem(CartItem item) {
        items.remove(item);
        item.setCart(null);
        touch();
    }

    public void clearItems() {
        items.clear();
        touch();
    }

    public void setPromotionCode(String promotionCode) {
        this.promotionCode = promotionCode;
        touch();
    }

    public void setUserSubject(String userSubject) {
        this.userSubject = userSubject;
        touch();
    }

    public void setAnonymousExpiresAt(OffsetDateTime anonymousExpiresAt) {
        this.anonymousExpiresAt = anonymousExpiresAt;
        touch();
    }

    public boolean isAnonymous() {
        return anonymousExpiresAt != null;
    }
}
