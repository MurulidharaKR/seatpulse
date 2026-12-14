package com.seatpulse.payment;

import com.seatpulse.booking.Booking;
import com.seatpulse.booking.BookingRepository;
import com.seatpulse.booking.BookingStatus;
import com.seatpulse.common.exception.BusinessRuleException;
import com.seatpulse.common.exception.ConflictException;
import com.seatpulse.common.exception.ResourceNotFoundException;
import com.seatpulse.show.SeatStatus;
import com.seatpulse.show.ShowSeat;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;

    @Transactional
    public PaymentOrderResponse createPaymentOrder(Long userId, String bookingRef) {
        Instant now = Instant.now();

        Booking booking = bookingRepository.findDetailedByBookingRef(bookingRef)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingRef));

        if (!booking.getUser().getId().equals(userId)) {
            throw new BusinessRuleException("You do not own this booking");
        }
        if (booking.getStatus() != BookingStatus.PENDING_PAYMENT) {
            throw new ConflictException("Booking is in state " + booking.getStatus() + " and cannot be paid");
        }
        if (!booking.getExpiresAt().isAfter(now)) {
            throw new ConflictException("Seat hold has already expired. Please lock seats again.");
        }

        return paymentRepository.findFirstByBookingIdAndStatus(booking.getId(), PaymentStatus.CREATED)
                .map(existing -> new PaymentOrderResponse(
                        booking.getBookingRef(),
                        existing.getGatewayOrderId(),
                        existing.getAmount(),
                        existing.getStatus(),
                        booking.getExpiresAt()
                ))
                .orElseGet(() -> {
                    Payment order = Payment.builder()
                            .booking(booking)
                            .gatewayOrderId("ord_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16))
                            .amount(booking.getTotalAmount())
                            .status(PaymentStatus.CREATED)
                            .build();
                    Payment saved = paymentRepository.save(order);
                    return new PaymentOrderResponse(
                            booking.getBookingRef(),
                            saved.getGatewayOrderId(),
                            saved.getAmount(),
                            saved.getStatus(),
                            booking.getExpiresAt()
                    );
                });
    }

    @Transactional
    public String processWebhook(PaymentWebhookPayload payload) {
        if (paymentRepository.existsByGatewayEventId(payload.eventId())
                || paymentRepository.existsByGatewayPaymentId(payload.gatewayPaymentId())) {
            log.info("Ignoring duplicate webhook event {} / payment {}", payload.eventId(), payload.gatewayPaymentId());
            return "ALREADY_PROCESSED";
        }

        Payment payment = paymentRepository.findDetailedByGatewayOrderId(payload.gatewayOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment order not found: " + payload.gatewayOrderId()));

        if (payment.getStatus() == PaymentStatus.SUCCEEDED) {
            return "ALREADY_CONFIRMED";
        }

        if (payment.getAmount().compareTo(payload.amount()) != 0) {
            throw new BusinessRuleException("Webhook amount mismatch for order " + payload.gatewayOrderId());
        }

        payment.setGatewayEventId(payload.eventId());
        payment.setGatewayPaymentId(payload.gatewayPaymentId());

        if (!"CAPTURED".equalsIgnoreCase(payload.status()) && !"SUCCEEDED".equalsIgnoreCase(payload.status())) {
            payment.setStatus(PaymentStatus.FAILED);
            return "PAYMENT_FAILED_RECORDED";
        }

        Booking booking = payment.getBooking();
        Instant now = Instant.now();

        if (booking.getStatus() != BookingStatus.PENDING_PAYMENT || !booking.getExpiresAt().isAfter(now)) {
            payment.setStatus(PaymentStatus.LATE_PAYMENT_REFUND_REQUIRED);
            log.warn("Late payment {} arrived after booking {} expired; flagged for refund",
                    payload.gatewayPaymentId(), booking.getBookingRef());
            return "LATE_PAYMENT_FLAGGED_FOR_REFUND";
        }

        payment.setStatus(PaymentStatus.SUCCEEDED);
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setTicketCode("TKT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());

        Long ownerUserId = booking.getUser().getId();
        for (ShowSeat seat : booking.getSeats()) {
            if (seat.getStatus() != SeatStatus.LOCKED || !ownerUserId.equals(seat.getLockedByUserId())) {
                throw new ConflictException("Seat lock ownership lost before confirmation");
            }
            seat.setStatus(SeatStatus.BOOKED);
            seat.setLockedByUserId(null);
            seat.setLockedUntil(null);
        }

        log.info("Confirmed booking {} with ticket code {}", booking.getBookingRef(), booking.getTicketCode());
        return "CONFIRMED:" + booking.getTicketCode();
    }
}