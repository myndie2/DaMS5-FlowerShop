package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.Vat;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface VatRepository extends JpaRepository<Vat, UUID> {

    List<Vat> findAllByOrderByCountryAscRateAscVatIdAsc();

}