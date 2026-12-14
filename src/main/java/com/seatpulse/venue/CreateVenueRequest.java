package com.seatpulse.venue;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record CreateVenueRequest(
        @NotBlank(message = "Venue name is required")
        String name,

        @NotBlank(message = "City is required")
        String city,

        @NotEmpty(message = "At least one row layout is required")
        @Valid
        List<RowConfig> rows
) {
    public record RowConfig(
            @NotBlank(message = "Row label is required")
            String rowLabel,

            @Min(value = 1, message = "Seat count must be at least 1")
            @Max(value = 100, message = "Seat count per row cannot exceed 100")
            int seatCount,

            @NotNull(message = "Seat tier is required")
            SeatTier tier
    ) {}
}