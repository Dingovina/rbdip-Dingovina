package com.rbdip.bookstore.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Characterization tests for {@link PricingCalculator} (lab 2): they pin the
 * CURRENT pricing behavior - discounts, coupons, thresholds and clamps,
 * including boundary and negative cases - so that any future change to the
 * class is a conscious decision, not an accident. Expected values are exact
 * BigDecimal arithmetic results, not "reasonable" prices.
 *
 * <p>These tests are also the mutation-testing target for lab 5 (reference
 * tests are excluded from the PIT run).
 */
class PricingCalculatorCharacterizationTest {

    private final PricingCalculator calculator = new PricingCalculator();

    private BigDecimal total(PricingCalculator.LineItem item, String customerType, String couponCode) {
        return calculator.calculateOrderTotal(List.of(item), customerType, couponCode);
    }

    @Test
    void vipCustomersGetTenPercentOff() {
        BigDecimal result = total(new PricingCalculator.LineItem(price("10.00"), 3), "vip", null);

        assertThat(result).isEqualByComparingTo("27.00");
    }

    @Test
    void wholesaleCustomersGetFifteenPercentOff() {
        BigDecimal result = total(new PricingCalculator.LineItem(price("10.00"), 3), "wholesale", null);

        assertThat(result).isEqualByComparingTo("25.50");
    }

    @Test
    void unknownCustomerTypeGetsNoDiscount() {
        BigDecimal result = total(new PricingCalculator.LineItem(price("50.00"), 2), "newbie", "UNKNOWN_COUPON");

        assertThat(result).isEqualByComparingTo("100.00");
    }

    @Test
    void nullCustomerTypeAndNullCouponGetNoDiscount() {
        BigDecimal result = total(new PricingCalculator.LineItem(price("50.00"), 2), null, null);

        assertThat(result).isEqualByComparingTo("100.00");
    }

    @Test
    void bulkDiscountStartsAboveTenItems() {
        // 11 items: 110.00 * 0.95 = 104.50
        assertThat(total(new PricingCalculator.LineItem(price("10.00"), 11), null, null))
                .isEqualByComparingTo("104.50");
    }

    @Test
    void exactlyTenItemsGetNoBulkDiscount() {
        assertThat(total(new PricingCalculator.LineItem(price("10.00"), 10), null, null))
                .isEqualByComparingTo("100.00");
    }

    @Test
    void bulkDiscountAppliesPerLineNotPerOrder() {
        // 2 * 5.00 = 10.00 (no bulk) + 11 * 20.00 * 0.95 = 209.00 -> 219.00
        List<PricingCalculator.LineItem> items = List.of(
                new PricingCalculator.LineItem(price("5.00"), 2),
                new PricingCalculator.LineItem(price("20.00"), 11));

        assertThat(calculator.calculateOrderTotal(items, null, null)).isEqualByComparingTo("219.00");
    }

    @Test
    void save10CouponSubtractsTen() {
        BigDecimal result = total(new PricingCalculator.LineItem(price("100.00"), 1), null, "SAVE10");

        assertThat(result).isEqualByComparingTo("90.00");
    }

    @Test
    void save10CouponCannotMakeTotalNegative() {
        // 5.00 - 10.00 = -5.00, clamped to zero
        BigDecimal result = total(new PricingCalculator.LineItem(price("5.00"), 1), null, "SAVE10");

        assertThat(result).isEqualByComparingTo("0.00");
    }

    @Test
    void negativeLineTotalIsClampedToZero() {
        BigDecimal result = total(new PricingCalculator.LineItem(price("-10.00"), 2), null, null);

        assertThat(result).isEqualByComparingTo("0.00");
    }

    @Test
    void save20PercentCouponAppliesTwentyPercentOff() {
        BigDecimal result = total(new PricingCalculator.LineItem(price("100.00"), 1), null, "SAVE20PERCENT");

        assertThat(result).isEqualByComparingTo("80.00");
    }

    @Test
    void largeOrderDiscountStartsAboveThousand() {
        // 3 * 400.00 = 1200.00 * 0.98 = 1176.00
        assertThat(total(new PricingCalculator.LineItem(price("400.00"), 3), null, null))
                .isEqualByComparingTo("1176.00");
    }

    @Test
    void exactlyThousandGetsNoLargeOrderDiscount() {
        assertThat(total(new PricingCalculator.LineItem(price("500.00"), 2), null, null))
                .isEqualByComparingTo("1000.00");
    }

    @Test
    void emptyOrderTotalsToZero() {
        assertThat(calculator.calculateOrderTotal(List.of(), null, null)).isEqualByComparingTo("0.00");
    }

    @Test
    void zeroQuantityLineContributesNothing() {
        BigDecimal result = total(new PricingCalculator.LineItem(price("100.00"), 0), null, null);

        assertThat(result).isEqualByComparingTo("0.00");
    }

    @Test
    void resultIsRoundedHalfUpToTwoDecimals() {
        // 10.005 rounds UP to 10.01 under HALF_UP (would be 10.00 under HALF_DOWN)
        BigDecimal result = total(new PricingCalculator.LineItem(price("10.005"), 1), null, null);

        assertThat(result).isEqualByComparingTo("10.01");
    }

    @Test
    void vipBulkAndCouponDiscountsStack() {
        // 11 * 100.00 * 0.95 (bulk) * 0.9 (vip) * 0.8 (SAVE20PERCENT) = 752.40
        BigDecimal result = total(new PricingCalculator.LineItem(price("100.00"), 11), "vip", "SAVE20PERCENT");

        assertThat(result).isEqualByComparingTo("752.40");
    }

    @Test
    void vipDiscountCountsIntoLargeOrderThreshold() {
        // 10 * 200.00 = 2000.00 * 0.9 (vip) = 1800.00 > 1000 * 0.98 = 1764.00
        BigDecimal result = total(new PricingCalculator.LineItem(price("200.00"), 10), "vip", null);

        assertThat(result).isEqualByComparingTo("1764.00");
    }

    private BigDecimal price(String value) {
        return new BigDecimal(value);
    }
}
