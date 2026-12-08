package com.rbdip.bookstore.order;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Pricing module: computes the order total from line items, customer type
 * and coupon code. Pure domain logic without framework or persistence
 * dependencies, so it stays directly unit-testable (characterization tests
 * are added in lab 2, PIT mutates this class in lab 5).
 */
public class PricingCalculator {

    /** Quantity from which the per-line bulk discount starts to apply. */
    private static final int BULK_DISCOUNT_MIN_QUANTITY = 10;

    private static final String VIP_CUSTOMER_TYPE = "vip";
    private static final String WHOLESALE_CUSTOMER_TYPE = "wholesale";
    private static final String SAVE10_COUPON_CODE = "SAVE10";
    private static final String SAVE20PERCENT_COUPON_CODE = "SAVE20PERCENT";

    // All factors are built from string literals on purpose: that keeps the
    // exact value and scale the previous inline literals produced, so the
    // observable pricing behavior is unchanged.
    private static final BigDecimal BULK_DISCOUNT_FACTOR = new BigDecimal("0.95");
    private static final BigDecimal VIP_DISCOUNT_FACTOR = new BigDecimal("0.9");
    private static final BigDecimal WHOLESALE_DISCOUNT_FACTOR = new BigDecimal("0.85");
    /** Absolute amount subtracted by the SAVE10 coupon. */
    private static final BigDecimal SAVE10_COUPON_DISCOUNT = BigDecimal.TEN;
    private static final BigDecimal SAVE20PERCENT_COUPON_FACTOR = new BigDecimal("0.8");

    private static final BigDecimal LARGE_ORDER_THRESHOLD = new BigDecimal("1000");
    private static final BigDecimal LARGE_ORDER_DISCOUNT_FACTOR = new BigDecimal("0.98");

    public record LineItem(BigDecimal price, int quantity) {
    }

    public BigDecimal calculateOrderTotal(List<LineItem> items, String customerType, String couponCode) {
        BigDecimal total = BigDecimal.ZERO;

        for (LineItem item : items) {
            BigDecimal linePrice = item.price().multiply(BigDecimal.valueOf(item.quantity()));
            if (item.quantity() > BULK_DISCOUNT_MIN_QUANTITY) {
                linePrice = linePrice.multiply(BULK_DISCOUNT_FACTOR);
            }
            total = total.add(linePrice);
        }

        if (VIP_CUSTOMER_TYPE.equals(customerType)) {
            total = total.multiply(VIP_DISCOUNT_FACTOR);
        } else if (WHOLESALE_CUSTOMER_TYPE.equals(customerType)) {
            total = total.multiply(WHOLESALE_DISCOUNT_FACTOR);
        }

        if (SAVE10_COUPON_CODE.equals(couponCode)) {
            total = total.subtract(SAVE10_COUPON_DISCOUNT);
        } else if (SAVE20PERCENT_COUPON_CODE.equals(couponCode)) {
            total = total.multiply(SAVE20PERCENT_COUPON_FACTOR);
        }

        if (total.compareTo(BigDecimal.ZERO) < 0) {
            total = BigDecimal.ZERO;
        }

        if (total.compareTo(LARGE_ORDER_THRESHOLD) > 0) {
            total = total.multiply(LARGE_ORDER_DISCOUNT_FACTOR);
        }

        return total.setScale(2, RoundingMode.HALF_UP);
    }
}
