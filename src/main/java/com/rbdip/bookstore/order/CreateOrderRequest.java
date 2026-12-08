package com.rbdip.bookstore.order;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateOrderRequest(
        @NotBlank(message = "customerFullName is required")
        String customerFullName,

        @NotBlank(message = "customerAddress is required")
        String customerAddress,

        String customerPhone,

        // Null is treated as "regular" by OrderService. NB: Spring's
        // @DefaultValue does NOT apply to JSON deserialization (it is a
        // config-binding annotation), so no annotation can provide the
        // default here.
        String customerType,
        String couponCode,

        @NotEmpty(message = "order must contain at least one item")
        @Valid
        List<Item> items) {

    public record Item(
            @NotNull(message = "productId is required")
            Long productId,

            @Positive(message = "quantity must be positive")
            Integer quantity) {

        public Item {
            if (quantity == null) {
                quantity = 1;
            }
        }
    }
}