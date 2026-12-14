package com.seatpulse.payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    boolean existsByGatewayEventId(String gatewayEventId);

    boolean existsByGatewayPaymentId(String gatewayPaymentId);

    Optional<Payment> findFirstByBookingIdAndStatus(Long bookingId, PaymentStatus status);

    @Query("""
        SELECT p FROM Payment p
        JOIN FETCH p.booking b
        JOIN FETCH b.show s
        JOIN FETCH s.venue
        JOIN FETCH b.seats ss
        JOIN FETCH ss.venueSeat
        WHERE p.gatewayOrderId = :gatewayOrderId
    """)
    Optional<Payment> findDetailedByGatewayOrderId(@Param("gatewayOrderId") String gatewayOrderId);
}