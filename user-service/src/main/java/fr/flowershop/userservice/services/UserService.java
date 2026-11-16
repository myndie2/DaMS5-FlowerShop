package fr.flowershop.userservice.services;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import fr.flowershop.userservice.dto.UserProfileRequest;
import fr.flowershop.userservice.dto.UserProfileResponse;
import fr.flowershop.userservice.models.User;
import fr.flowershop.userservice.repositories.UserRepository;

@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    // 1. Initialisation du profil à la première connexion (POST)
    public UserProfileResponse createProfile(String keycloakId, UserProfileRequest request) {
        // Règle métier : On vérifie que l'utilisateur n'a pas déjà un profil
        if (userRepository.existsByKeycloakId(keycloakId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Le profil existe déjà pour cet utilisateur.");
        }
        
        // On transforme le DTO (Request) en Entité (User)
        User user = new User();
        user.setKeycloakId(keycloakId); // Le lien avec Keycloak
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        user.setEmail(request.email());
        user.setPhone(request.phone());
        
        // On sauvegarde en base de données
        User savedUser = userRepository.save(user);
        
        // On renvoie un DTO (Response)
        return mapToResponse(savedUser);
    }

    // 2. Consultation du profil (GET)
    public UserProfileResponse getProfile(String keycloakId) {
        // Règle métier : On cherche l'utilisateur, s'il n'existe pas -> Erreur 404
        User user = userRepository.findByKeycloakId(keycloakId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Profil introuvable."));
        
        return mapToResponse(user);
    }

    // 3. Mise à jour des informations (PUT)
    public UserProfileResponse updateProfile(String keycloakId, UserProfileRequest request) {
        // Règle métier : On cherche l'utilisateur avant de le modifier
        User user = userRepository.findByKeycloakId(keycloakId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Profil introuvable."));
        
        // On met à jour les champs
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        user.setEmail(request.email());
        user.setPhone(request.phone());
        
        // On sauvegarde la modification
        User updatedUser = userRepository.save(user);
        
        return mapToResponse(updatedUser);
    }

    // Méthode utilitaire interne pour transformer une Entité en DTO Response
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