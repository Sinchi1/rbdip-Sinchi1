package com.rbdip.bookstore.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PricingCalculatorTest {

    private final PricingCalculator calculator = new PricingCalculator();

    @ParameterizedTest
    @CsvSource({
        "10, 1, regular, , 10.00",
        "10, 10, regular, , 100.00",
        "10, 11, regular, , 104.50",
        "100, 1, vip, , 90.00",
        "100, 1, wholesale, , 85.00",
        "100, 1, unknown, , 100.00",
        "100, 1, VIP, , 100.00",
        "100, 1, , , 100.00",
        "100, 1, regular, SAVE10, 90.00",
        "100, 1, regular, SAVE20PERCENT, 80.00",
        "100, 1, regular, unknown, 100.00",
        "100, 1, regular, save10, 100.00",
        "9, 1, regular, SAVE10, 0.00",
        "10, 1, regular, SAVE10, 0.00",
        "11, 1, regular, SAVE10, 1.00",
        "100, 1, vip, SAVE10, 80.00",
        "100, 1, wholesale, SAVE10, 75.00",
        "100, 11, vip, SAVE20PERCENT, 752.40",
        "100, 11, wholesale, SAVE20PERCENT, 710.60",
        "999.99, 1, regular, , 999.99",
        "1000, 1, regular, , 1000.00",
        "1000.01, 1, regular, , 980.01",
        "1010, 1, regular, SAVE10, 1000.00",
        "1200, 1, vip, SAVE10, 1048.60",
        "1111.11, 1, vip, , 1000.00",
        "1.004, 1, regular, , 1.00",
        "1.005, 1, regular, , 1.01",
        "0, 1, regular, , 0.00",
        "10, 0, regular, , 0.00",
        "-10, 1, regular, , 0.00",
        "10, -1, regular, , 0.00"
    })
    void calculatesTotalForDiscountsAndBoundaryValues(
            BigDecimal price, int quantity, String customerType, String couponCode, BigDecimal expected) {
        BigDecimal total = calculator.calculateOrderTotal(
                List.of(new PricingCalculator.LineItem(price, quantity)), customerType, couponCode);

        assertThat(total).isEqualTo(expected);
    }

    @Test
    void returnsZeroForEmptyOrder() {
        assertThat(calculator.calculateOrderTotal(List.of(), "regular", null)).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    void appliesBulkDiscountToEachLineSeparately() {
        List<PricingCalculator.LineItem> items = List.of(
                new PricingCalculator.LineItem(new BigDecimal("10"), 10),
                new PricingCalculator.LineItem(new BigDecimal("20"), 11));

        assertThat(calculator.calculateOrderTotal(items, "regular", "SAVE10"))
                .isEqualTo(new BigDecimal("299.00"));
    }

    @Test
    void roundsOnlyAfterSummingAllItems() {
        List<PricingCalculator.LineItem> items = List.of(
                new PricingCalculator.LineItem(new BigDecimal("0.004"), 1),
                new PricingCalculator.LineItem(new BigDecimal("0.004"), 1));

        assertThat(calculator.calculateOrderTotal(items, "regular", null))
                .isEqualTo(new BigDecimal("0.01"));
    }

    @Test
    void rejectsNullItems() {
        assertThatNullPointerException().isThrownBy(() -> calculator.calculateOrderTotal(null, "regular", null));
    }

    @Test
    void rejectsNullPrice() {
        List<PricingCalculator.LineItem> items = List.of(new PricingCalculator.LineItem(null, 1));

        assertThatNullPointerException().isThrownBy(() -> calculator.calculateOrderTotal(items, "regular", null));
    }
}
