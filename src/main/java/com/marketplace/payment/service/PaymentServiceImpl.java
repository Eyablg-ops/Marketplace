package com.marketplace.payment.service;

import com.marketplace.payment.dto.request.CreatePaymentRequest;
import com.marketplace.payment.dto.request.RefundRequest;
import com.marketplace.payment.dto.response.PaymentIntentResponse;
import com.marketplace.payment.dto.response.PaymentResponse;
import com.marketplace.payment.dto.response.RefundResponse;
import com.marketplace.payment.entity.Payment;
import com.marketplace.payment.entity.Refund;
import com.marketplace.payment.enums.PaymentProvider;
import com.marketplace.payment.enums.PaymentStatus;
import com.marketplace.payment.enums.RefundStatus;
import com.marketplace.payment.event.PaymentEventType;
import com.marketplace.payment.exception.PaymentException;
import com.marketplace.payment.exception.ResourceNotFoundException;
import com.marketplace.payment.repository.PaymentRepository;
import com.marketplace.payment.repository.RefundRepository;
import com.stripe.model.PaymentIntent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PaymentServiceImpl implements PaymentService {

    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final StripePaymentGateway stripeGateway;
    private final PaymentEventPublisher eventPublisher;

    @Override
    @Transactional
    public PaymentIntentResponse createPayment(CreatePaymentRequest request, String ownerEmail) {
        Payment payment = Payment.builder()
                .ownerEmail(ownerEmail)
                .orderId(request.orderId())
                .amountCents(request.amountCents())
                .currency(request.currency())
                .status(PaymentStatus.PENDING)
                .provider(PaymentProvider.STRIPE)
                .paymentMethod(request.paymentMethod())
                .build();
        payment = paymentRepository.save(payment);

        PaymentIntent intent = stripeGateway.createPaymentIntent(payment);
        payment.setStripePaymentIntentId(intent.getId());
        payment.setStatus(PaymentStatus.PROCESSING);
        paymentRepository.save(payment);

        return new PaymentIntentResponse(
                payment.getId(),
                intent.getId(),
                intent.getClientSecret(),
                payment.getStatus()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentResponse getPayment(Long paymentId, String ownerEmail) {
        return toResponse(findOwned(paymentId, ownerEmail));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentResponse> getMyPayments(String ownerEmail) {
        return paymentRepository.findByOwnerEmail(ownerEmail).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public RefundResponse refund(Long paymentId, RefundRequest request, String ownerEmail) {
        Payment payment = findOwned(paymentId, ownerEmail);
        if (payment.getStatus() != PaymentStatus.SUCCEEDED) {
            throw new PaymentException("Only SUCCEEDED payments can be refunded");
        }

        Refund refund = Refund.builder()
                .payment(payment)
                .amountCents(request.amountCents() != null ? request.amountCents() : payment.getAmountCents())
                .reason(request.reason())
                .status(RefundStatus.PENDING)
                .build();
        refundRepository.save(refund);

        com.stripe.model.Refund stripeRefund = stripeGateway.createRefund(payment, request.amountCents(), request.reason());
        refund.setStripeRefundId(stripeRefund.getId());
        refund.setStatus(RefundStatus.SUCCEEDED);
        refundRepository.save(refund);

        boolean fullRefund = refund.getAmountCents().equals(payment.getAmountCents());
        payment.setStatus(fullRefund ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED);
        paymentRepository.save(payment);

        eventPublisher.publish(PaymentEventType.PAYMENT_REFUNDED, payment);

        return new RefundResponse(
                refund.getId(),
                payment.getId(),
                refund.getAmountCents(),
                refund.getReason(),
                refund.getStatus(),
                refund.getStripeRefundId(),
                refund.getCreatedAt()
        );
    }

    @Override
    @Transactional
    public void markSucceeded(String stripePaymentIntentId) {
        Payment payment = findByStripeId(stripePaymentIntentId);
        if (payment.getStatus() != PaymentStatus.PROCESSING && payment.getStatus() != PaymentStatus.PENDING) {
            return;
        }
        payment.setStatus(PaymentStatus.SUCCEEDED);
        paymentRepository.save(payment);
        eventPublisher.publish(PaymentEventType.PAYMENT_SUCCEEDED, payment);
    }

    @Override
    @Transactional
    public void markFailed(String stripePaymentIntentId) {
        Payment payment = findByStripeId(stripePaymentIntentId);
        if (payment.getStatus() != PaymentStatus.PROCESSING && payment.getStatus() != PaymentStatus.PENDING) {
            return;
        }
        payment.setStatus(PaymentStatus.FAILED);
        paymentRepository.save(payment);
        eventPublisher.publish(PaymentEventType.PAYMENT_FAILED, payment);
    }

    @Override
    @Transactional
    public void markCanceled(String stripePaymentIntentId) {
        Payment payment = findByStripeId(stripePaymentIntentId);
        if (payment.getStatus() != PaymentStatus.PROCESSING && payment.getStatus() != PaymentStatus.PENDING) {
            return;
        }
        payment.setStatus(PaymentStatus.CANCELED);
        paymentRepository.save(payment);
    }

    @Override
    @Transactional
    public void markRefunded(String stripePaymentIntentId) {
        Payment payment = findByStripeId(stripePaymentIntentId);
        if (payment.getStatus() != PaymentStatus.SUCCEEDED) {
            return;
        }
        payment.setStatus(PaymentStatus.REFUNDED);
        paymentRepository.save(payment);
        eventPublisher.publish(PaymentEventType.PAYMENT_REFUNDED, payment);
    }

    private Payment findByStripeId(String stripePaymentIntentId) {
        return paymentRepository.findByStripePaymentIntentId(stripePaymentIntentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found for Stripe id " + stripePaymentIntentId));
    }

    private Payment findOwned(Long paymentId, String ownerEmail) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));
        if (!payment.getOwnerEmail().equals(ownerEmail)) {
            throw new PaymentException("Payment does not belong to the current user");
        }
        return payment;
    }

    private PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getOrderId(),
                payment.getAmountCents(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getProvider(),
                payment.getCreatedAt()
        );
    }
}