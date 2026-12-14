package com.seatpulse.show;

import java.time.Instant;

public record ShowSummaryResponse(
        Long id,
        String title,
        Long venueId,
        String venueName,
        String city,
        Instant startsAt,
        int holdDurationSeconds,
        int totalSeatsGenerated
) {}