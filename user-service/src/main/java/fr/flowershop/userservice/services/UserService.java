package fr.flowershop.userservice.services;

import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import fr.flowershop.userservice.dto.RegisterRequest;
import fr.flowershop.userservice.dto.UserProfileRequest;
import fr.flowershop.userservice.dto.UserProfileResponse;
import fr.flowershop.userservice.models.User;
import fr.flowershop.userservice.repositories.UserRepository;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final KeycloakAdminClient keycloakAdminClient;

    public UserService(UserRepository userRepository, KeycloakAdminClient keycloakAdminClient) {
        this.userRepository = userRepository;
        this.keycloakAdminClient = keycloakAdminClient;
    }

    public UserProfileResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Un compte existe déjà avec cet e-mail.");
        }

        String keycloakId = keycloakAdminClient.createUser(
            normalizedEmail,
            request.firstName().trim(),
            request.lastName().trim(),
            request.password()
        );

        try {
            User user = new User();
            user.setKeycloakId(keycloakId);
            user.setFirstName(request.firstName().trim());
            user.setLastName(request.lastName().trim());
            user.setEmail(normalizedEmail);
            user.setPhone(request.phone() != null ? request.phone().trim() : null);

            User savedUser = userRepository.save(user);
            return mapToResponse(savedUser);
        } catch (Exception ex) {
            keycloakAdminClient.deleteUser(keycloakId);
            throw ex;
        }
    }

    // 1. Initialisation du profil à la première connexion (POST)
    public UserProfileResponse createProfile(String keycloakId, UserProfileRequest request) {
        if (userRepository.existsByKeycloakId(keycloakId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Le profil existe déjà pour cet utilisateur.");
        }

        User user = new User();
        user.setKeycloakId(keycloakId);
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        user.setEmail(request.email());
        user.setPhone(request.phone());

        User savedUser = userRepository.save(user);
        return mapToResponse(savedUser);
    }

    // 2. Consultation du profil (GET)
    public UserProfileResponse getProfile(String keycloakId) {
        User user = userRepository.findByKeycloakId(keycloakId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Profil introuvable."));

        return mapToResponse(user);
    }

    // 3. Mise à jour des informations (PUT)
    public UserProfileResponse updateProfile(String keycloakId, UserProfileRequest request) {
        User user = userRepository.findByKeycloakId(keycloakId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Profil introuvable."));

        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        user.setEmail(request.email());
        user.setPhone(request.phone());

        User updatedUser = userRepository.save(user);
        return mapToResponse(updatedUser);
    }

    private UserProfileResponse mapToResponse(User user) {
        return new UserProfileResponse(
            user.getId(),
            user.getFirstName(),
            user.getLastName(),
            user.getEmail(),
            user.getPhone()
        );
    }
}
