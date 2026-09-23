package com.marketplace.payment.service;

import com.marketplace.payment.exception.WebhookSignatureException;
import com.stripe.model.Charge;
import com.stripe.model.Event;
import com.stripe.model.PaymentIntent;
import com.stripe.model.StripeObject;
import com.stripe.net.Webhook;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StripeWebhookService {

    @Value("${stripe.webhook-secret}")
    private String webhookSecret;

    private final PaymentService paymentService;

    public void handle(String payload, String signature) {
        Event event = constructEvent(payload, signature);
        switch (event.getType()) {
            case "payment_intent.succeeded" -> {
                PaymentIntent intent = extract(event, PaymentIntent.class);
                paymentService.markSucceeded(intent.getId());
            }
            case "payment_intent.payment_failed" -> {
                PaymentIntent intent = extract(event, PaymentIntent.class);
                paymentService.markFailed(intent.getId());
            }
            case "payment_intent.canceled" -> {
                PaymentIntent intent = extract(event, PaymentIntent.class);
                paymentService.markCanceled(intent.getId());
            }
            case "charge.refunded" -> {
                Charge charge = extract(event, Charge.class);
                paymentService.markRefunded(charge.getPaymentIntent());
            }
            default -> {
            }
        }
    }

    private Event constructEvent(String payload, String signature) {
        try {
            return Webhook.constructEvent(payload, signature, webhookSecret);
        } catch (Exception e) {
            throw new WebhookSignatureException("Invalid Stripe webhook signature", e);
        }
    }

    private <T extends StripeObject> T extract(Event event, Class<T> type) {
        StripeObject object = event.getDataObjectDeserializer().getObject()
                .orElseThrow(() -> new WebhookSignatureException("No object for event " + event.getType()));
        return type.cast(object);
    }
}