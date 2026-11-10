package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product>  {

    Optional<Product> findByProductIdAndDeletedAtIsNull(UUID productId);

    List<Product> findAllByDeletedAtIsNullOrderByProductIdAsc();

    List<Product> findAllByActiveTrueAndDeletedAtIsNullOrderByProductIdAsc();
}