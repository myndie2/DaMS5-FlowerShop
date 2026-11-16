package fr.flowershop.userservice.controllers;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import fr.flowershop.userservice.dto.UserProfileRequest;
import fr.flowershop.userservice.dto.UserProfileResponse;
import fr.flowershop.userservice.services.UserService;

@RestController
@RequestMapping("/api/v1/users/profile")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    // POST /api/v1/users/profile : Initialiser le profil
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public UserProfileResponse initProfile(
            @AuthenticationPrincipal Jwt jwt, 
            @RequestBody UserProfileRequest request) {
        
        return userService.createProfile(jwt.getSubject(), request);
    }

    // GET /api/v1/users/profile : Consulter son propre profil
    @GetMapping
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public UserProfileResponse getProfile(@AuthenticationPrincipal Jwt jwt) {
        
        return userService.getProfile(jwt.getSubject());
    }

    // PUT /api/v1/users/profile : Mettre à jour son propre profil
    @PutMapping
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public UserProfileResponse updateProfile(
            @AuthenticationPrincipal Jwt jwt, 
            @RequestBody UserProfileRequest request) {
        
        return userService.updateProfile(jwt.getSubject(), request);
    }
}