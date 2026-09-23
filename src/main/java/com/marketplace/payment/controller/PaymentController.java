package com.marketplace.payment.controller;

import com.marketplace.payment.dto.request.CreatePaymentRequest;
import com.marketplace.payment.dto.request.RefundRequest;
import com.marketplace.payment.dto.response.PaymentIntentResponse;
import com.marketplace.payment.dto.response.PaymentResponse;
import com.marketplace.payment.dto.response.RefundResponse;
import com.marketplace.payment.service.PaymentService;
import com.marketplace.payment.service.StripeWebhookService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;
    private final StripeWebhookService webhookService;

    @PostMapping
    public PaymentIntentResponse create(@Valid @RequestBody CreatePaymentRequest request,
                                        Authentication authentication) {
        return paymentService.createPayment(request, authentication.getName());
    }

    @GetMapping
    public List<PaymentResponse> myPayments(Authentication authentication) {
        return paymentService.getMyPayments(authentication.getName());
    }

    @GetMapping("/{paymentId}")
    public PaymentResponse get(@PathVariable Long paymentId, Authentication authentication) {
        return paymentService.getPayment(paymentId, authentication.getName());
    }

    @PostMapping("/{paymentId}/refund")
    public RefundResponse refund(@PathVariable Long paymentId,
                                 @Valid @RequestBody RefundRequest request,
                                 Authentication authentication) {
        return paymentService.refund(paymentId, request, authentication.getName());
    }

    @PostMapping("/webhook")
    public ResponseEntity<Void> webhook(@RequestBody String payload,
                                        @RequestHeader("Stripe-Signature") String signature) {
        webhookService.handle(payload, signature);
        return ResponseEntity.ok().build();
    }
}