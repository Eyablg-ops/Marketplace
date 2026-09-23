package com.marketplace.payment.dto.response;

import com.marketplace.payment.enums.RefundStatus;

import java.time.LocalDateTime;

public record RefundResponse(
        Long refundId,
        Long paymentId,
        Long amountCents,
        String reason,
        RefundStatus status,
        String stripeRefundId,
        LocalDateTime createdAt
) {}