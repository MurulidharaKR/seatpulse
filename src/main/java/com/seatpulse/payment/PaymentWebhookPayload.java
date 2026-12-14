package com.seatpulse.payment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record PaymentWebhookPayload(
        @NotBlank(message = "Gateway event ID is required")
        String eventId,

        @NotBlank(message = "Gateway order ID is required")
        String gatewayOrderId,

        @NotBlank(message = "Gateway payment ID is required")
        String gatewayPaymentId,

        @NotNull(message = "Amount is required")
        BigDecimal amount,

        @NotBlank(message = "Event status is required")
        String status
) {}