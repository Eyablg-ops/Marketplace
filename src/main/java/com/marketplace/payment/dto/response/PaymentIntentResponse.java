package com.marketplace.payment.dto.response;

import com.marketplace.payment.enums.PaymentStatus;

public record PaymentIntentResponse(
        Long paymentId,
        String stripePaymentIntentId,
        String clientSecret,
        PaymentStatus status
) {}