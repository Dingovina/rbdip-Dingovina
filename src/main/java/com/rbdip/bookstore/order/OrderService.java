package com.rbdip.bookstore.order;

import com.rbdip.bookstore.product.Product;
import com.rbdip.bookstore.product.ProductRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Coordinates the "place an order" use case. It owns none of the individual
 * responsibilities itself: request validation lives in the Bean Validation
 * constraints of {@link CreateOrderRequest} (enforced by the web layer),
 * price calculation is delegated to {@link PricingCalculator}, persistence
 * goes through the Spring Data repositories, and customer notification is
 * delegated to {@link EmailNotificationService}.
 */
@Service
public class OrderService {

    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final PricingCalculator pricingCalculator = new PricingCalculator();
    private final EmailNotificationService emailNotificationService;

    public OrderService(
            ProductRepository productRepository,
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            EmailNotificationService emailNotificationService) {
        this.productRepository = productRepository;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.emailNotificationService = emailNotificationService;
    }

    @Transactional
    public Order createOrder(CreateOrderRequest request) {
        List<PendingItem> pendingItems = resolvePendingItems(request.items());

        String customerType = Objects.requireNonNullElse(request.customerType(), "regular");
        BigDecimal total = pricingCalculator.calculateOrderTotal(
                toPricingLineItems(pendingItems), customerType, request.couponCode());

        Order order = orderRepository.save(new Order(
                request.customerFullName(),
                request.customerAddress(),
                request.customerPhone(),
                Order.STATUS_NEW));

        for (PendingItem pendingItem : pendingItems) {
            Product product = pendingItem.product();
            orderItemRepository.save(new OrderItem(
                    order.getId(), product.getName(), product.getPrice(), pendingItem.quantity()));
        }

        emailNotificationService.sendOrderConfirmation(request.customerFullName(), order.getId(), total);

        return order;
    }

    private List<PendingItem> resolvePendingItems(List<CreateOrderRequest.Item> requestedItems) {
        List<PendingItem> pendingItems = new ArrayList<>();
        for (CreateOrderRequest.Item requestedItem : requestedItems) {
            Product product = productRepository.findById(requestedItem.productId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "product " + requestedItem.productId() + " not found"));
            pendingItems.add(new PendingItem(product, requestedItem.quantity()));
        }
        return pendingItems;
    }

    private List<PricingCalculator.LineItem> toPricingLineItems(List<PendingItem> pendingItems) {
        List<PricingCalculator.LineItem> lineItems = new ArrayList<>();
        for (PendingItem pendingItem : pendingItems) {
            Product product = pendingItem.product();
            lineItems.add(new PricingCalculator.LineItem(product.getPrice(), pendingItem.quantity()));
        }
        return lineItems;
    }

    /** A product already resolved from the database, paired with the ordered quantity. */
    private record PendingItem(Product product, int quantity) {
    }
}
