package com.marketplace.payment.dto.response;

import com.marketplace.payment.enums.PaymentProvider;
import com.marketplace.payment.enums.PaymentStatus;

import java.time.LocalDateTime;

public record PaymentResponse(
        Long paymentId,
        Long orderId,
        Long amountCents,
        String currency,
        PaymentStatus status,
        PaymentProvider provider,
        LocalDateTime createdAt
) {}