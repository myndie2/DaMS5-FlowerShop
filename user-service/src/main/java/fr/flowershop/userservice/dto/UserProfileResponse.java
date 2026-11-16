package fr.flowershop.userservice.dto;

import java.util.UUID;

public record UserProfileResponse(
    UUID id,
    String firstName,
    String lastName,
    String email,
    String phone
) {}