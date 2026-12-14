package com.seatpulse.booking;

import com.seatpulse.show.SeatStatus;
import com.seatpulse.show.ShowSeat;
import com.seatpulse.show.ShowSeatRepository;
import com.seatpulse.user.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class HoldExpirationScheduler {

    private static final int MAX_EXPIRED_HOLDS_BEFORE_COOLDOWN = 3;
    private static final int COOLDOWN_MINUTES = 10;

    private final BookingRepository bookingRepository;
    private final ShowSeatRepository showSeatRepository;

    @Scheduled(fixedDelay = 15000)
    @Transactional
    public void releaseExpiredHolds() {
        Instant now = Instant.now();
        List<Booking> expiredBookings = bookingRepository.findExpiredPendingBookings(now);

        for (Booking booking : expiredBookings) {
            booking.setStatus(BookingStatus.EXPIRED);

            for (ShowSeat seat : booking.getSeats()) {
                if (seat.getStatus() == SeatStatus.LOCKED
                        && booking.getUser().getId().equals(seat.getLockedByUserId())) {
                    seat.setStatus(SeatStatus.AVAILABLE);
                    seat.setLockedByUserId(null);
                    seat.setLockedUntil(null);
                }
            }

            User user = booking.getUser();
            int strikes = user.getExpiredHoldCount() + 1;
            if (strikes >= MAX_EXPIRED_HOLDS_BEFORE_COOLDOWN) {
                user.setExpiredHoldCount(0);
                user.setCooldownUntil(now.plus(COOLDOWN_MINUTES, ChronoUnit.MINUTES));
                log.warn("User {} placed on {}-minute cooldown after {} expired holds",
                        user.getId(), COOLDOWN_MINUTES, MAX_EXPIRED_HOLDS_BEFORE_COOLDOWN);
            } else {
                user.setExpiredHoldCount(strikes);
            }
        }

        List<ShowSeat> orphanedSeats = showSeatRepository.findExpiredLockedSeats(now);
        for (ShowSeat seat : orphanedSeats) {
            seat.setStatus(SeatStatus.AVAILABLE);
            seat.setLockedByUserId(null);
            seat.setLockedUntil(null);
        }

        if (!expiredBookings.isEmpty() || !orphanedSeats.isEmpty()) {
            log.info("Reclaimed {} expired bookings and {} orphaned seat locks",
                    expiredBookings.size(), orphanedSeats.size());
        }
    }
}