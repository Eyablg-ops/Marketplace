package com.marketplace.payment.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreatePaymentRequest(
        @NotNull Long orderId,
        @NotNull @Min(1) Long amountCents,
        @NotBlank @Size(min = 3, max = 3) String currency,
        String paymentMethod
) {}