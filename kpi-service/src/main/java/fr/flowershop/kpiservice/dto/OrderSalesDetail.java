package fr.flowershop.kpiservice.dto;

import java.util.List;

public record OrderSalesDetail(String status, List<OrderSalesLine> items) {
}