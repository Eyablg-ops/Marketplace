package com.marketplace.payment.service;

import com.marketplace.payment.entity.Payment;
import com.marketplace.payment.exception.PaymentException;
import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class StripePaymentGateway {

    private final StripeClient stripeClient;

    public PaymentIntent createPaymentIntent(Payment payment) {
        PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                .setAmount(payment.getAmountCents())
                .setCurrency(payment.getCurrency())
                .setAutomaticPaymentMethods(
                        PaymentIntentCreateParams.AutomaticPaymentMethods.builder()
                                .setEnabled(true)
                                .build())
                .putAllMetadata(Map.of(
                        "paymentId", payment.getId().toString(),
                        "orderId", payment.getOrderId().toString(),
                        "ownerEmail", payment.getOwnerEmail()
                ))
                .build();
        try {
            return stripeClient.paymentIntents().create(params);
        } catch (StripeException e) {
            throw new PaymentException("Failed to create Stripe PaymentIntent: " + e.getMessage(), e);
        }
    }

    public Refund createRefund(Payment payment, Long amountCents, String reason) {
        RefundCreateParams.Builder builder = RefundCreateParams.builder()
                .setPaymentIntent(payment.getStripePaymentIntentId());
        if (amountCents != null) {
            builder.setAmount(amountCents);
        }
        if (reason != null) {
            builder.setReason(RefundCreateParams.Reason.REQUESTED_BY_CUSTOMER);
        }
        try {
            return stripeClient.refunds().create(builder.build());
        } catch (StripeException e) {
            throw new PaymentException("Failed to create Stripe refund: " + e.getMessage(), e);
        }
    }
}