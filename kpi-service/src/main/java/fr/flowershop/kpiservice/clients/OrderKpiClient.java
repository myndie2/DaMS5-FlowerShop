package fr.flowershop.kpiservice.clients;

import java.time.Instant;

public interface OrderKpiClient {

    long countOrders(Instant createdFrom, Instant createdBefore, String status);
}