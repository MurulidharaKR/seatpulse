package com.seatpulse.show;

import com.seatpulse.venue.SeatTier;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

public record CreateShowRequest(
        @NotBlank(message = "Show title is required")
        String title,

        @NotNull(message = "Venue ID is required")
        Long venueId,

        @NotNull(message = "Start time is required")
        @Future(message = "Show start time must be in the future")
        Instant startsAt,

        @Min(value = 60, message = "Hold duration must be at least 60 seconds")
        @Max(value = 1800, message = "Hold duration cannot exceed 1800 seconds")
        Integer holdDurationSeconds,

        @NotEmpty(message = "Tier pricing map is required")
        Map<SeatTier, @NotNull @DecimalMin("1.00") BigDecimal> tierPrices
) {}