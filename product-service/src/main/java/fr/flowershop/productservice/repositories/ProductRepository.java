package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product>  {

    Optional<Product> findByProductIdAndDeletedAtIsNull(UUID productId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.productId = :productId and p.deletedAt is null")
    Optional<Product> lockNonDeletedProduct(@Param("productId") UUID productId);

}