package fr.flowershop.productservice.services;

import fr.flowershop.productservice.dto.VatRequest;
import fr.flowershop.productservice.models.Vat;
import fr.flowershop.productservice.repositories.VatRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class VatService {

    private final VatRepository vatRepository;

    public VatService(VatRepository vatRepository) {
        this.vatRepository = vatRepository;
    }

    @Transactional(readOnly = true)
    public List<Vat> findAll() {
        return vatRepository.findAllByOrderByCountryAscRateAscVatIdAsc();
    }

    @Transactional(readOnly = true)
    public Optional<Vat> findById(UUID vatId) {
        return vatRepository.findById(vatId);
    }

    @Transactional
    public Vat create(VatRequest request) {
        Vat vat = new Vat(UUID.randomUUID(), request.label(), request.rate(), request.country());
        return vatRepository.save(vat);
    }

    @Transactional
    public Optional<Vat> update(UUID vatId, VatRequest request) {
        Optional<Vat> result = vatRepository.findById(vatId);

        if (result.isEmpty()) {
            return Optional.empty();
        }

        Vat vat = result.get();

        vat.setLabel(request.label());
        vat.setRate(request.rate());
        vat.setCountry(request.country());

        return Optional.of(vat);
    }
}