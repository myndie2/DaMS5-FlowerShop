package fr.flowershop.userservice.unit.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.userservice.services.AddressService;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;

import fr.flowershop.userservice.dto.AddressRequest;
import fr.flowershop.userservice.dto.AddressResponse;
import fr.flowershop.userservice.models.Address;
import fr.flowershop.userservice.models.User;
import fr.flowershop.userservice.repositories.AddressRepository;
import fr.flowershop.userservice.repositories.UserRepository;

@ExtendWith(MockitoExtension.class)
@Tag("unit")
class AddressServiceUnitTest {

    @Mock
    private AddressRepository addressRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private AddressService addressService;

    private User mockUser;
    private Address mockAddress;
    private final String KEYCLOAK_ID = "user-123";
    private final UUID ADDRESS_ID = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        mockUser = new User();
        mockUser.setId(UUID.randomUUID());
        mockUser.setKeycloakId(KEYCLOAK_ID);

        mockAddress = new Address();
        mockAddress.setId(ADDRESS_ID);
        mockAddress.setUser(mockUser);
    }

    @Test
    void createAddress_Success() {
        AddressRequest request = new AddressRequest();
        request.setCity("Montpellier");

        when(userRepository.findByKeycloakId(KEYCLOAK_ID)).thenReturn(Optional.of(mockUser));
        when(addressRepository.save(any(Address.class))).thenAnswer(i -> {
            Address a = i.getArgument(0);
            a.setId(ADDRESS_ID);
            return a;
        });

        AddressResponse response = addressService.createAddress(KEYCLOAK_ID, request);

        assertNotNull(response.getId());
        assertEquals("Montpellier", response.getCity());
        verify(addressRepository).save(any(Address.class));
    }

    @Test
    void deleteAddress_FailsIfWrongOwner() {
        User otherUser = new User();
        otherUser.setKeycloakId("hacker-456");
        mockAddress.setUser(otherUser);

        when(addressRepository.findById(ADDRESS_ID)).thenReturn(Optional.of(mockAddress));

        Exception exception = assertThrows(RuntimeException.class, () -> 
            addressService.deleteAddress(KEYCLOAK_ID, ADDRESS_ID)
        );

        assertEquals("Accès refusé : Cette adresse ne vous appartient pas", exception.getMessage());
        verify(addressRepository, never()).delete(any());
    }
}