package com.rbdip.bookstore.order;

import com.rbdip.bookstore.customer.Customer;
import com.rbdip.bookstore.customer.CustomerRepository;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class OrderWriter {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final CustomerRepository customerRepository;

    public OrderWriter(
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            CustomerRepository customerRepository) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.customerRepository = customerRepository;
    }

    public Order save(CreateOrderRequest request, List<ValidatedOrderItem> items) {
        customerRepository.insertIfAbsent(
                request.customerFullName(), request.customerAddress(), request.customerPhone());
        Customer customer = customerRepository.findByFullNameAndAddressAndPhone(
                        request.customerFullName(), request.customerAddress(), request.customerPhone())
                .orElseThrow();
        Order order = orderRepository.save(new Order(customer, "new"));
        for (ValidatedOrderItem item : items) {
            orderItemRepository.save(new OrderItem(order.getId(), item.product(), item.quantity()));
        }
        return order;
    }
}
