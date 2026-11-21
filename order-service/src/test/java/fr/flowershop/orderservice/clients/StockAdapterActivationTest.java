package fr.flowershop.orderservice.clients;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import fr.flowershop.orderservice.support.PostgresIntegrationTest;
import fr.flowershop.orderservice.ports.StockReservationPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {"flowershop.orders.stock.http-enabled=true",
        "flowershop.orders.catalog-base-url=http://127.0.0.1:18082"})
class StockAdapterActivationTest extends PostgresIntegrationTest {
    @Autowired private StockReservationPort stock;

    @Test void selectsHttpAdapterWhenEnabled() {
        assertInstanceOf(HttpStockReservation.class, stock);
    }
}
