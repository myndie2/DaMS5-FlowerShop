package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "product_images")
public class ProductImage {

    @Id
    @Column(name = "image_id", nullable = false)
    private UUID imageId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "storage_key", nullable = false, unique = true, length = 255)
    private String storageKey;

    @Column(nullable = false, length = 2048)
    private String url;

    @Column(nullable = false)
    private int position;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // Constructeur utilisé par JPA.
    protected ProductImage() {
    }

    public ProductImage(
            UUID imageId,
            UUID variantId,
            String storageKey,
            String url,
            int position,
            String contentType,
            long sizeBytes,
            Instant createdAt
    ) {
        this.imageId = imageId;
        this.variantId = variantId;
        this.storageKey = storageKey;
        this.url = url;
        this.position = position;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.createdAt = createdAt;
    }

    public UUID getImageId() {
        return imageId;
    }

    public UUID getVariantId() {
        return variantId;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public String getUrl() {
        return url;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public String getContentType() {
        return contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}