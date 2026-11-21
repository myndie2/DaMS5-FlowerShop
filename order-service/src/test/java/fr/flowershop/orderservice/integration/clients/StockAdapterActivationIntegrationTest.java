package fr.flowershop.orderservice.integration.clients;

import fr.flowershop.orderservice.clients.HttpStockReservation;
import org.junit.jupiter.api.Tag;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import fr.flowershop.orderservice.support.PostgresTestSupport;
import fr.flowershop.orderservice.ports.StockReservationPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {"flowershop.orders.stock.http-enabled=true",
        "flowershop.orders.catalog-base-url=http://127.0.0.1:18082"})
@Tag("integration")
class StockAdapterActivationIntegrationTest extends PostgresTestSupport {
    @Autowired private StockReservationPort stock;

    @Test void selectsHttpAdapterWhenEnabled() {
        assertInstanceOf(HttpStockReservation.class, stock);
    }
}
