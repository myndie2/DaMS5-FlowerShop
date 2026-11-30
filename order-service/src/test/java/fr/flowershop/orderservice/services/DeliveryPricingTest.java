package fr.flowershop.orderservice.services;

import fr.flowershop.orderservice.models.AddressSnapshot;
import fr.flowershop.orderservice.models.DeliveryMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("unit")
class DeliveryPricingTest {
    private AddressSnapshot address(String city, String postalCode, String country) {
        return new AddressSnapshot("Client", "1 rue des Fleurs", postalCode, city, country);
    }

    @Test
    void chargesThreeEurosForMontpellierAndNothingForPickup() {
        assertEquals(300, DeliveryPricing.shippingCents(DeliveryMode.HOME_DELIVERY,
                address("Montpellier", "34070", "FR")));
        assertEquals(0, DeliveryPricing.shippingCents(DeliveryMode.STORE_PICKUP, null));
    }

    @Test
    void rejectsAddressesOutsideTheDeliveryArea() {
        assertThrows(CheckoutException.class, () -> DeliveryPricing.shippingCents(DeliveryMode.HOME_DELIVERY,
                address("Paris", "75000", "FR")));
        assertThrows(CheckoutException.class, () -> DeliveryPricing.shippingCents(DeliveryMode.HOME_DELIVERY,
                address("Montpellier", "34000", "BE")));
    }
}
