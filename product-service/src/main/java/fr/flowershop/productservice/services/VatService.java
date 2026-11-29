package fr.flowershop.productservice.services;

import fr.flowershop.productservice.dto.VatRequest;
import fr.flowershop.productservice.exceptions.VatConflictException;
import fr.flowershop.productservice.models.Vat;
import fr.flowershop.productservice.repositories.VatRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class VatService {

    private static final BigDecimal MAX_RATE = new BigDecimal("100.00");
    private final VatRepository vatRepository;

    public VatService(VatRepository vatRepository) {
        this.vatRepository = vatRepository;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<Vat> findAll() {
        return vatRepository.findAllByOrderByCountryAscRateAscVatIdAsc();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public Optional<Vat> findById(UUID vatId) {
        return vatRepository.findById(vatId);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Vat create(VatRequest request) {
        if (!isValidRate(request.rate())) {
            throw new IllegalArgumentException("VAT rate must be between 0 and 100 with at most two decimals");
        }
        Vat vat = new Vat(UUID.randomUUID(), request.label(), request.rate(), request.country());
        return vatRepository.save(vat);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Optional<Vat> update(UUID vatId, VatRequest request, long expectedVersion) {
        if (!isValidRate(request.rate())) {
            throw new IllegalArgumentException("VAT rate must be between 0 and 100 with at most two decimals");
        }
        Optional<Vat> result = vatRepository.lockById(vatId);

        if (result.isEmpty()) {
            return Optional.empty();
        }

        Vat vat = result.get();
        if (vat.getVersion() != expectedVersion) {
            throw new VatConflictException();
        }

        vat.setLabel(request.label());
        vat.setRate(request.rate());
        vat.setCountry(request.country());

        vatRepository.flush();
        return Optional.of(vat);
    }

    static boolean isValidRate(BigDecimal rate) {
        return rate != null && rate.signum() >= 0 && rate.compareTo(MAX_RATE) <= 0 && rate.scale() <= 2;
    }
}
