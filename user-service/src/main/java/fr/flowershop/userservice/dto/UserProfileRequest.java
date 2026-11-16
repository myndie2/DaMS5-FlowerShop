package fr.flowershop.userservice.dto;

public record UserProfileRequest(
    String firstName,
    String lastName,
    String email,
    String phone
) {}