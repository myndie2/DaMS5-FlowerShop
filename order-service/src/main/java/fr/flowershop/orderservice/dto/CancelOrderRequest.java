package fr.flowershop.orderservice.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record CancelOrderRequest(@NotNull @Min(0) Long expectedVersion) { }
