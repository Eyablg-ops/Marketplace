package com.marketplace.payment.dto.request;

import jakarta.validation.constraints.Min;

public record RefundRequest(
        @Min(1) Long amountCents,
        String reason
) {}