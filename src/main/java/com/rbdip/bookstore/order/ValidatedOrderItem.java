package com.rbdip.bookstore.order;

import com.rbdip.bookstore.product.Product;

public record ValidatedOrderItem(Product product, int quantity) {
}
