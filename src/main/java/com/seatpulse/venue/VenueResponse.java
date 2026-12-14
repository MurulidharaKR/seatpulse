package com.seatpulse.venue;

public record VenueResponse(
        Long id,
        String name,
        String city,
        int totalSeats
) {}