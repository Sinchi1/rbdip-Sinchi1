package com.rbdip.bookstore.order;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private final OrderValidator orderValidator;
    private final PricingCalculator pricingCalculator;
    private final OrderWriter orderWriter;
    private final OrderNotifier orderNotifier;

    public OrderService(
            OrderValidator orderValidator,
            PricingCalculator pricingCalculator,
            OrderWriter orderWriter,
            OrderNotifier orderNotifier) {
        this.orderValidator = orderValidator;
        this.pricingCalculator = pricingCalculator;
        this.orderWriter = orderWriter;
        this.orderNotifier = orderNotifier;
    }

    @Transactional
    public Order createOrder(CreateOrderRequest request) {
        List<ValidatedOrderItem> items = orderValidator.validate(request);
        List<PricingCalculator.LineItem> lineItems = items.stream()
                .map(item -> new PricingCalculator.LineItem(item.product().getPrice(), item.quantity()))
                .toList();
        BigDecimal total = pricingCalculator.calculateOrderTotal(
                lineItems, request.customerType() == null ? "regular" : request.customerType(), request.couponCode());
        Order order = orderWriter.save(request, items);
        orderNotifier.sendConfirmationEmail(request.customerFullName(), order.getId(), total);
        return order;
    }
}
