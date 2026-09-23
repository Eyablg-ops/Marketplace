package com.marketplace.payment.event;

import com.marketplace.payment.enums.PaymentStatus;

import java.time.LocalDateTime;

public record PaymentEvent(
        PaymentEventType type,
        Long paymentId,
        Long orderId,
        Long amountCents,
        String currency,
        PaymentStatus status,
        String ownerEmail,
        LocalDateTime occurredAt
) {}