package fr.flowershop.userservice.services;

import fr.flowershop.userservice.dto.AddressRequest;
import fr.flowershop.userservice.dto.AddressResponse;
import fr.flowershop.userservice.models.Address;
import fr.flowershop.userservice.models.User;
import fr.flowershop.userservice.repositories.AddressRepository;
import fr.flowershop.userservice.repositories.UserRepository;
import fr.flowershop.userservice.exceptions.ResourceNotFoundException;
import fr.flowershop.userservice.exceptions.ResourceAccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AddressService {

    private final AddressRepository addressRepository;
    private final UserRepository userRepository;

    public AddressService(AddressRepository addressRepository, UserRepository userRepository) {
        this.addressRepository = addressRepository;
        this.userRepository = userRepository;
    }

    public AddressResponse createAddress(String keycloakId, AddressRequest request) {
        User user = userRepository.findByKeycloakId(keycloakId)
                .orElseThrow(() -> new ResourceNotFoundException("Utilisateur introuvable"));

        Address address = new Address();
        address.setUser(user);
        address.setAddress(request.getAddress());
        address.setAddressLine2(request.getAddressLine2());
        address.setPostalCode(request.getPostalCode());
        address.setCity(request.getCity());
        address.setCountry(request.getCountry());

        Address savedAddress = addressRepository.save(address);
        return mapToResponse(savedAddress);
    }

    public List<AddressResponse> getUserAddresses(String keycloakId) {
        User user = userRepository.findByKeycloakId(keycloakId)
                .orElseThrow(() -> new ResourceNotFoundException("Utilisateur introuvable"));
        
        return addressRepository.findByUserId(user.getId())
                .stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    public AddressResponse updateAddress(String keycloakId, UUID addressId, AddressRequest request) {
        Address address = getAddressIfOwnedByUser(keycloakId, addressId);

        address.setAddress(request.getAddress());
        address.setAddressLine2(request.getAddressLine2());
        address.setPostalCode(request.getPostalCode());
        address.setCity(request.getCity());
        address.setCountry(request.getCountry());

        Address updatedAddress = addressRepository.save(address);
        return mapToResponse(updatedAddress);
    }

    public void deleteAddress(String keycloakId, UUID addressId) {
        Address address = getAddressIfOwnedByUser(keycloakId, addressId);
        addressRepository.delete(address);
    }

    // Méthodes utilitaires privées

    private Address getAddressIfOwnedByUser(String keycloakId, UUID addressId) {
        Address address = addressRepository.findById(addressId)
                .orElseThrow(() -> new ResourceNotFoundException("Adresse introuvable avec l'ID : " + addressId));

        // Contrôle de sécurité strict : vérifie que l'adresse appartient bien au sub du JWT
        if (!address.getUser().getKeycloakId().equals(keycloakId)) {
            throw new ResourceAccessDeniedException("Accès refusé : Cette adresse ne vous appartient pas");
        }
        return address;
    }

    private AddressResponse mapToResponse(Address address) {
        AddressResponse response = new AddressResponse();
        response.setId(address.getId());
        response.setAddress(address.getAddress());
        response.setAddressLine2(address.getAddressLine2());
        response.setPostalCode(address.getPostalCode());
        response.setCity(address.getCity());
        response.setCountry(address.getCountry());
        return response;
    }
}