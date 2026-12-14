package com.seatpulse.payment;

import com.seatpulse.common.exception.BusinessRuleException;
import com.seatpulse.security.UserPrincipal;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final PaymentService paymentService;
    private final WebhookSignatureVerifier signatureVerifier;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    public PaymentController(
            PaymentService paymentService,
            WebhookSignatureVerifier signatureVerifier,
            ObjectMapper objectMapper,
            Validator validator) {
        this.paymentService = paymentService;
        this.signatureVerifier = signatureVerifier;
        this.objectMapper = objectMapper;
        this.validator = validator;
    }

    @PostMapping("/orders/{bookingRef}")
    public ResponseEntity<PaymentOrderResponse> createOrder(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String bookingRef) {
        PaymentOrderResponse response = paymentService.createPaymentOrder(principal.getId(), bookingRef);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/webhook")
    public ResponseEntity<Object> handleWebhook(
            @RequestHeader(name = "X-Webhook-Signature", required = false)
            String signature,
            @RequestBody
            String rawPayload) {

        if (!signatureVerifier.isValid(rawPayload, signature)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid X-Webhook-Signature"));
        }

        PaymentWebhookPayload payload = objectMapper.readValue(rawPayload, PaymentWebhookPayload.class);
        Set<ConstraintViolation<PaymentWebhookPayload>> violations = validator.validate(payload);
        if (!violations.isEmpty()) {
            String details = violations.stream()
                    .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                    .collect(Collectors.joining(", "));
            throw new BusinessRuleException("Invalid webhook payload: " + details);
        }

        String outcome = paymentService.processWebhook(payload);
        return ResponseEntity.ok(Map.of("status", outcome));
    }

    @PostMapping("/webhook/sign-test")
    public ResponseEntity<Object> signTestPayload(
            @RequestBody
            String rawPayload) {
        String sig = signatureVerifier.computeSignature(rawPayload);
        return ResponseEntity.ok(Map.of("X-Webhook-Signature", sig));
    }
}