package com.seatpulse.booking;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record LockSeatsRequest(
        @NotNull(message = "Show ID is required")
        Long showId,

        @NotEmpty(message = "At least one seat ID must be selected")
        @Size(max = 6, message = "You can lock a maximum of 6 seats per booking")
        List<@NotNull Long> showSeatIds
) {}