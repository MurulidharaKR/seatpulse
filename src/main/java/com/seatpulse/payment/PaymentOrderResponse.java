package com.seatpulse.payment;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentOrderResponse(
        String bookingRef,
        String gatewayOrderId,
        BigDecimal amount,
        PaymentStatus status,
        Instant holdExpiresAt
) {}