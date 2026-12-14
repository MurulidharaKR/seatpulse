package com.seatpulse.show;

import com.seatpulse.venue.SeatTier;
import java.math.BigDecimal;
import java.time.Instant;

public record ShowSeatResponse(
        Long showSeatId,
        String rowLabel,
        int seatNumber,
        SeatTier tier,
        BigDecimal price,
        SeatStatus status,
        Instant lockedUntil
) {}