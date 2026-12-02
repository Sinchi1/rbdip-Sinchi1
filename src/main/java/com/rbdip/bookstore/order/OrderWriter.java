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
        Customer customer = findCustomer(request);
        Order order = orderRepository.save(new Order(customer, "new"));
        for (ValidatedOrderItem item : items) {
            orderItemRepository.save(new OrderItem(order.getId(), item.product(), item.quantity()));
        }
        return order;
    }

    private Customer findCustomer(CreateOrderRequest request) {
        String fullName = request.customerFullName();
        int separator = fullName.indexOf(' ');
        boolean hasLastName = separator > 0 && separator < fullName.length() - 1;
        String firstName = hasLastName ? fullName.substring(0, separator) : fullName;
        String lastName = hasLastName ? fullName.substring(separator + 1) : "";
        customerRepository.insertIfAbsent(firstName, lastName, request.customerAddress(), request.customerPhone());
        return customerRepository.findByFirstNameAndLastNameAndAddressAndPhone(
                        firstName, lastName, request.customerAddress(), request.customerPhone())
                .orElseThrow();
    }
}
