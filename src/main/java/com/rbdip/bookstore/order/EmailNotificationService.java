package com.rbdip.bookstore.order;

import java.math.BigDecimal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Notifies the customer about placed orders. No real mail transport is
 * configured in the training project, so "sending" an email is emulated
 * with a log record - but the responsibility itself lives here, isolated
 * from the order placement flow in {@link OrderService}.
 */
@Service
public class EmailNotificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationService.class);

    public void sendOrderConfirmation(String customerName, Long orderId, BigDecimal total) {
        log.info("[email] Dear {}, your order #{} for {} has been placed.", customerName, orderId, total);
    }
}
