package com.marketplace.payment.service;

import com.marketplace.payment.entity.Payment;
import com.marketplace.payment.event.PaymentEvent;
import com.marketplace.payment.event.PaymentEventType;
import lombok.RequiredArgsConstructor;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class PaymentEventPublisher {

    public static final String PAYMENT_EVENTS_OUT = "paymentEvents-out-0";

    private final StreamBridge streamBridge;

    public void publish(PaymentEventType type, Payment payment) {
        streamBridge.send(PAYMENT_EVENTS_OUT, new PaymentEvent(
                type,
                payment.getId(),
                payment.getOrderId(),
                payment.getAmountCents(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getOwnerEmail(),
                LocalDateTime.now()
        ));
    }
}