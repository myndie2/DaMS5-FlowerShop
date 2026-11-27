package fr.flowershop.kpiservice.clients;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import fr.flowershop.kpiservice.dto.OrderSalesDetail;
import fr.flowershop.kpiservice.dto.PaidOrderPage;

public interface OrderKpiClient {

    long countOrders(Instant createdFrom, Instant createdBefore, String status);

    PaidOrderPage findPaidOrders(Instant createdFrom, Instant createdBefore, int page);

    OrderSalesDetail findOrderSalesDetail(UUID orderId);
}