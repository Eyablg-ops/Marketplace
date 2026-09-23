package com.marketplace.payment.service;

import com.marketplace.payment.dto.request.CreatePaymentRequest;
import com.marketplace.payment.dto.request.RefundRequest;
import com.marketplace.payment.dto.response.PaymentIntentResponse;
import com.marketplace.payment.dto.response.PaymentResponse;
import com.marketplace.payment.dto.response.RefundResponse;

import java.util.List;

public interface PaymentService {

    PaymentIntentResponse createPayment(CreatePaymentRequest request, String ownerEmail);

    PaymentResponse getPayment(Long paymentId, String ownerEmail);

    List<PaymentResponse> getMyPayments(String ownerEmail);

    RefundResponse refund(Long paymentId, RefundRequest request, String ownerEmail);

    void markSucceeded(String stripePaymentIntentId);

    void markFailed(String stripePaymentIntentId);

    void markCanceled(String stripePaymentIntentId);

    void markRefunded(String stripePaymentIntentId);
}