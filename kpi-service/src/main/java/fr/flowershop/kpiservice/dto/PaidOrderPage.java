package fr.flowershop.kpiservice.dto;

import java.util.List;

public record PaidOrderPage(List<PaidOrder> content, int totalPages) {
}