package com.rbdip.bookstore.order;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Модуль расчёта цены заказа. Намеренно почти не покрыт тестами и
 * содержит magic numbers / нечитаемые ветвления скидок - цель для
 * характеризационных тестов (ЛР2) и mutation-testing гейта PIT (ЛР5).
 */
@Component
public class PricingCalculator {

    private static final int BULK_QUANTITY_THRESHOLD = 10;
    private static final int MONEY_SCALE = 2;
    private static final BigDecimal BULK_PRICE_FACTOR = new BigDecimal("0.95");
    private static final BigDecimal VIP_PRICE_FACTOR = new BigDecimal("0.9");
    private static final BigDecimal WHOLESALE_PRICE_FACTOR = new BigDecimal("0.85");
    private static final BigDecimal COUPON_PRICE_FACTOR = new BigDecimal("0.8");
    private static final BigDecimal LARGE_ORDER_THRESHOLD = new BigDecimal("1000");
    private static final BigDecimal LARGE_ORDER_PRICE_FACTOR = new BigDecimal("0.98");

    public record LineItem(BigDecimal price, int quantity) {
    }

    public BigDecimal calculateOrderTotal(List<LineItem> items, String customerType, String couponCode) {
        BigDecimal total = BigDecimal.ZERO;

        for (LineItem item : items) {
            BigDecimal linePrice = item.price().multiply(BigDecimal.valueOf(item.quantity()));
            if (item.quantity() > BULK_QUANTITY_THRESHOLD) {
                linePrice = linePrice.multiply(BULK_PRICE_FACTOR);
            }
            total = total.add(linePrice);
        }

        if ("vip".equals(customerType)) {
            total = total.multiply(VIP_PRICE_FACTOR);
        } else if ("wholesale".equals(customerType)) {
            total = total.multiply(WHOLESALE_PRICE_FACTOR);
        }

        if ("SAVE10".equals(couponCode)) {
            total = total.subtract(BigDecimal.TEN);
        } else if ("SAVE20PERCENT".equals(couponCode)) {
            total = total.multiply(COUPON_PRICE_FACTOR);
        }

        if (total.compareTo(BigDecimal.ZERO) < 0) {
            total = BigDecimal.ZERO;
        }

        if (total.compareTo(LARGE_ORDER_THRESHOLD) > 0) {
            total = total.multiply(LARGE_ORDER_PRICE_FACTOR);
        }

        return total.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }
}
