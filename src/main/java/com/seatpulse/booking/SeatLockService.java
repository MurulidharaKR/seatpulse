package com.seatpulse.booking;

import com.seatpulse.common.exception.BusinessRuleException;
import com.seatpulse.common.exception.ConflictException;
import com.seatpulse.common.exception.ResourceNotFoundException;
import com.seatpulse.show.SeatStatus;
import com.seatpulse.show.Show;
import com.seatpulse.show.ShowRepository;
import com.seatpulse.show.ShowSeat;
import com.seatpulse.show.ShowSeatRepository;
import com.seatpulse.user.User;
import com.seatpulse.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SeatLockService {

    private final ShowRepository showRepository;
    private final ShowSeatRepository showSeatRepository;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;

    @Transactional
    public BookingResponse lockSeats(Long userId, LockSeatsRequest request) {
        Instant now = Instant.now();

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (user.getCooldownUntil() != null && user.getCooldownUntil().isAfter(now)) {
            long secondsLeft = Duration.between(now, user.getCooldownUntil()).toSeconds();
            throw new BusinessRuleException(
                    "Account is in temporary cooldown due to repeated expired seat holds. Try again in " + secondsLeft + " seconds."
            );
        }

        if (bookingRepository.hasActiveHold(userId, now)) {
            throw new ConflictException("You already have an active seat hold awaiting payment. Complete or release it first.");
        }

        Show show = showRepository.findById(request.showId())
                .orElseThrow(() -> new ResourceNotFoundException("Show not found with id: " + request.showId()));

        if (!show.getStartsAt().isAfter(now)) {
            throw new BusinessRuleException("Cannot book seats for a show that has already started");
        }

        List<Long> sortedSeatIds = request.showSeatIds().stream()
                .distinct()
                .sorted()
                .toList();

        List<ShowSeat> lockedCandidates = showSeatRepository.findAllByIdForUpdate(show.getId(), sortedSeatIds);
        if (lockedCandidates.size() != sortedSeatIds.size()) {
            throw new ResourceNotFoundException("One or more requested seats do not belong to show " + show.getId());
        }

        for (ShowSeat seat : lockedCandidates) {
            boolean isCurrentlyLocked = seat.getStatus() == SeatStatus.LOCKED
                    && seat.getLockedUntil() != null
                    && seat.getLockedUntil().isAfter(now);

            if (seat.getStatus() == SeatStatus.BOOKED || isCurrentlyLocked) {
                throw new ConflictException(
                        "Seat " + seat.getVenueSeat().getRowLabel() + seat.getVenueSeat().getSeatNumber() + " is no longer available"
                );
            }
        }

        Instant expiresAt = now.plusSeconds(show.getHoldDurationSeconds());
        BigDecimal totalAmount = BigDecimal.ZERO;

        for (ShowSeat seat : lockedCandidates) {
            seat.setStatus(SeatStatus.LOCKED);
            seat.setLockedByUserId(userId);
            seat.setLockedUntil(expiresAt);
            totalAmount = totalAmount.add(seat.getPrice());
        }
        showSeatRepository.saveAll(lockedCandidates);

        Booking booking = Booking.builder()
                .bookingRef("BKG-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .user(user)
                .show(show)
                .totalAmount(totalAmount)
                .status(BookingStatus.PENDING_PAYMENT)
                .expiresAt(expiresAt)
                .seats(lockedCandidates)
                .build();

        Booking saved = bookingRepository.save(booking);
        return toResponse(saved);
    }

    @Transactional
    public void releaseHold(Long userId, String bookingRef) {
        Booking booking = bookingRepository.findDetailedByBookingRef(bookingRef)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingRef));

        if (!booking.getUser().getId().equals(userId)) {
            throw new BusinessRuleException("You do not own this booking");
        }
        if (booking.getStatus() != BookingStatus.PENDING_PAYMENT) {
            throw new ConflictException("Only PENDING_PAYMENT bookings can be released");
        }

        booking.setStatus(BookingStatus.CANCELLED);
        for (ShowSeat seat : booking.getSeats()) {
            if (seat.getStatus() == SeatStatus.LOCKED && userId.equals(seat.getLockedByUserId())) {
                seat.setStatus(SeatStatus.AVAILABLE);
                seat.setLockedByUserId(null);
                seat.setLockedUntil(null);
            }
        }
    }

    @Transactional(readOnly = true)
    public List<BookingResponse> getUserBookings(Long userId) {
        return bookingRepository.findDetailedByUserId(userId).stream()
                .map(this::toResponse)
                .toList();
    }

    public BookingResponse toResponse(Booking booking) {
        List<BookingResponse.BookedSeatDto> seatDtos = booking.getSeats().stream()
                .map(ss -> new BookingResponse.BookedSeatDto(
                        ss.getId(),
                        ss.getVenueSeat().getRowLabel(),
                        ss.getVenueSeat().getSeatNumber(),
                        ss.getVenueSeat().getTier(),
                        ss.getPrice()
                ))
                .toList();

        return new BookingResponse(
                booking.getBookingRef(),
                booking.getTicketCode(),
                booking.getStatus(),
                booking.getShow().getId(),
                booking.getShow().getTitle(),
                booking.getShow().getVenue().getName(),
                booking.getShow().getStartsAt(),
                booking.getTotalAmount(),
                booking.getExpiresAt(),
                seatDtos
        );
    }
}