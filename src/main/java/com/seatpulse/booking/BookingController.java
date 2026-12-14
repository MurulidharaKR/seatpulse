package com.seatpulse.booking;

import com.seatpulse.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final SeatLockService seatLockService;

    @PostMapping("/lock")
    public ResponseEntity<BookingResponse> lockSeats(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody LockSeatsRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(seatLockService.lockSeats(principal.getId(), request));
    }

    @DeleteMapping("/{bookingRef}/release")
    public ResponseEntity<Void> releaseHold(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String bookingRef) {
        seatLockService.releaseHold(principal.getId(), bookingRef);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/my")
    public ResponseEntity<List<BookingResponse>> getMyBookings(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(seatLockService.getUserBookings(principal.getId()));
    }
}