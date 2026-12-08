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
    private final CustomerRepository customerRepository;
    private final PricingCalculator pricingCalculator = new PricingCalculator();
    private final EmailNotificationService emailNotificationService;

    public OrderService(
            ProductRepository productRepository,
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            CustomerRepository customerRepository,
            EmailNotificationService emailNotificationService) {
        this.productRepository = productRepository;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.customerRepository = customerRepository;
        this.emailNotificationService = emailNotificationService;
    }

    @Transactional
    public Order createOrder(CreateOrderRequest request) {
        List<PendingItem> pendingItems = resolvePendingItems(request.items());

        String customerType = Objects.requireNonNullElse(request.customerType(), "regular");
        BigDecimal total = pricingCalculator.calculateOrderTotal(
                toPricingLineItems(pendingItems), customerType, request.couponCode());

        Customer customer = resolveCustomer(
                splitFullName(request.customerFullName()),
                request.customerAddress(),
                request.customerPhone());
        Order order = orderRepository.save(new Order(customer, Order.STATUS_NEW));

        for (PendingItem pendingItem : pendingItems) {
            Product product = pendingItem.product();
            orderItemRepository.save(new OrderItem(
                    order.getId(), product, pendingItem.quantity()));
        }

        emailNotificationService.sendOrderConfirmation(request.customerFullName(), order.getId(), total);

        return order;
    }

    /**
     * Reuses an existing customer with the exact same contact data, or
     * registers a new one. Null last name/address/phone must compare as
     * equal to null, hence the explicit Objects.equals filtering.
     */
    private Customer resolveCustomer(SplitName name, String address, String phone) {
        return customerRepository.findByFirstName(name.firstName()).stream()
                .filter(candidate -> Objects.equals(candidate.getLastName(), name.lastName())
                        && Objects.equals(candidate.getAddress(), address)
                        && Objects.equals(candidate.getPhone(), phone))
                .findFirst()
                .orElseGet(() -> customerRepository.save(
                        new Customer(name.firstName(), name.lastName(), address, phone)));
    }

    /**
     * Splits the free-form customer name: the first word becomes the first
     * name, everything after the first space becomes the last name (null
     * for single-word names). {@link Customer#getFullName()} reconstructs
     * the original string exactly.
     */
    private static SplitName splitFullName(String fullName) {
        int separatorIndex = fullName.indexOf(' ');
        if (separatorIndex < 0) {
            return new SplitName(fullName, null);
        }
        return new SplitName(
                fullName.substring(0, separatorIndex),
                fullName.substring(separatorIndex + 1));
    }

    private record SplitName(String firstName, String lastName) {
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
