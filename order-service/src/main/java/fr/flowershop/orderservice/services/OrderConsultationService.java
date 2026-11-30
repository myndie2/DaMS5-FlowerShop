package fr.flowershop.orderservice.services;

import fr.flowershop.orderservice.dto.*;
import fr.flowershop.orderservice.models.Order;
import fr.flowershop.orderservice.repositories.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class OrderConsultationService {
    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final DeliveryRepository deliveries;

    public OrderConsultationService(OrderRepository orders, PaymentRepository payments, RefundRepository refunds,
                                    DeliveryRepository deliveries) {
        this.orders = orders;
        this.payments = payments;
        this.refunds = refunds;
        this.deliveries = deliveries;
    }

    public OrderPage ownOrders(String subject, OrderQuery query) {
        return OrderPage.from(orders.findAll(filters(query).and((root, criteria, builder) ->
                builder.equal(root.get("customerSubject"), subject)), query.pageable()));
    }

    public OrderDetailView ownOrder(UUID id, String subject) {
        return detail(orders.findByIdAndCustomerSubject(id, subject).orElseThrow(OrderConsultationService::notFound), true);
    }

    @PreAuthorize("hasRole('ADMIN')")
    public OrderPage allOrders(OrderQuery query) {
        return OrderPage.from(orders.findAll(filters(query), query.pageable()));
    }

    @PreAuthorize("hasRole('ADMIN')")
    public OrderDetailView anyOrder(UUID id) {
        return detail(orders.findWithItemsById(id).orElseThrow(OrderConsultationService::notFound), false);
    }

    private OrderDetailView detail(Order order, boolean includeDeliveryAddress) {
        return OrderDetailView.from(order, payments.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId()),
                refunds.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId()), deliveries.findByOrderId(order.getId()).orElse(null),
                includeDeliveryAddress);
    }

    private Specification<Order> filters(OrderQuery query) {
        return (root, criteria, builder) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if (query.status() != null) { predicates.add(builder.equal(root.get("status"), query.status())); }
            if (query.createdFrom() != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get("createdAt"), query.createdFrom()));
            }
            if (query.createdBefore() != null) {
                predicates.add(builder.lessThan(root.get("createdAt"), query.createdBefore()));
            }
            return builder.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }

    private static CheckoutException notFound() {
        return new CheckoutException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Commande introuvable.");
    }
}
