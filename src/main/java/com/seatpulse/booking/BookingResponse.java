package com.seatpulse.booking;

import com.seatpulse.venue.SeatTier;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record BookingResponse(
        String bookingRef,
        String ticketCode,
        BookingStatus status,
        Long showId,
        String showTitle,
        String venueName,
        Instant startsAt,
        BigDecimal totalAmount,
        Instant expiresAt,
        List<BookedSeatDto> seats
) {
    public record BookedSeatDto(
            Long showSeatId,
            String rowLabel,
            int seatNumber,
            SeatTier tier,
            BigDecimal price
    ) {}
}