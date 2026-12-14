package com.seatpulse.booking;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @Query("""
        SELECT COUNT(b) > 0 FROM Booking b
        WHERE b.user.id = :userId
          AND b.status = com.seatpulse.booking.BookingStatus.PENDING_PAYMENT
          AND b.expiresAt > :now
    """)
    boolean hasActiveHold(@Param("userId") Long userId, @Param("now") Instant now);

    @Query("""
        SELECT DISTINCT b FROM Booking b
        JOIN FETCH b.user
        JOIN FETCH b.seats
        WHERE b.status = com.seatpulse.booking.BookingStatus.PENDING_PAYMENT
          AND b.expiresAt < :now
    """)
    List<Booking> findExpiredPendingBookings(@Param("now") Instant now);

    @Query("""
        SELECT b FROM Booking b
        JOIN FETCH b.show s
        JOIN FETCH s.venue
        JOIN FETCH b.seats ss
        JOIN FETCH ss.venueSeat
        WHERE b.bookingRef = :bookingRef
    """)
    Optional<Booking> findDetailedByBookingRef(@Param("bookingRef") String bookingRef);

    @Query("""
        SELECT DISTINCT b FROM Booking b
        JOIN FETCH b.show s
        JOIN FETCH s.venue
        JOIN FETCH b.seats ss
        JOIN FETCH ss.venueSeat
        WHERE b.user.id = :userId
        ORDER BY b.createdAt DESC
    """)
    List<Booking> findDetailedByUserId(@Param("userId") Long userId);
}