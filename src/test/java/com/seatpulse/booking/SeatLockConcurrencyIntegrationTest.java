package com.seatpulse.booking;

import com.seatpulse.common.exception.ConflictException;
import com.seatpulse.payment.PaymentOrderResponse;
import com.seatpulse.payment.PaymentRepository;
import com.seatpulse.payment.PaymentService;
import com.seatpulse.payment.PaymentWebhookPayload;
import com.seatpulse.show.SeatStatus;
import com.seatpulse.show.Show;
import com.seatpulse.show.ShowRepository;
import com.seatpulse.show.ShowSeat;
import com.seatpulse.show.ShowSeatRepository;
import com.seatpulse.user.Role;
import com.seatpulse.user.User;
import com.seatpulse.user.UserRepository;
import com.seatpulse.venue.SeatTier;
import com.seatpulse.venue.Venue;
import com.seatpulse.venue.VenueRepository;
import com.seatpulse.venue.VenueSeat;
import com.seatpulse.venue.VenueSeatRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class SeatLockConcurrencyIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired private SeatLockService seatLockService;
    @Autowired private PaymentService paymentService;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private VenueRepository venueRepository;
    @Autowired private VenueSeatRepository venueSeatRepository;
    @Autowired private ShowRepository showRepository;
    @Autowired private ShowSeatRepository showSeatRepository;
    @Autowired private BookingRepository bookingRepository;

    private Show testShow;
    private List<ShowSeat> showSeats;

    @BeforeEach
    void setUp() {
        paymentRepository.deleteAll();
        bookingRepository.deleteAll();
        showSeatRepository.deleteAll();
        showRepository.deleteAll();
        venueSeatRepository.deleteAll();
        venueRepository.deleteAll();
        userRepository.deleteAll();

        Venue venue = venueRepository.save(Venue.builder()
                .name("IMAX Concurrency Arena")
                .city("Bengaluru")
                .build());

        List<VenueSeat> venueSeats = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            venueSeats.add(VenueSeat.builder()
                    .venue(venue)
                    .rowLabel("A")
                    .seatNumber(i)
                    .tier(SeatTier.VIP)
                    .build());
        }
        venueSeats = venueSeatRepository.saveAll(venueSeats);

        testShow = showRepository.save(Show.builder()
                .venue(venue)
                .title("High-Load Premiere")
                .startsAt(Instant.now().plus(2, ChronoUnit.DAYS))
                .holdDurationSeconds(420)
                .build());

        List<ShowSeat> seatsToCreate = new ArrayList<>();
        for (VenueSeat vs : venueSeats) {
            seatsToCreate.add(ShowSeat.builder()
                    .show(testShow)
                    .venueSeat(vs)
                    .status(SeatStatus.AVAILABLE)
                    .price(new BigDecimal("850.00"))
                    .build());
        }
        showSeats = showSeatRepository.saveAll(seatsToCreate);
    }

    @Test
    void thirtyConcurrentUsersRacingForOneSeat_onlyOneSucceedsZeroDoubleBookings() throws Exception {
        int threadCount = 30;
        Long contestedSeatId = showSeats.getFirst().getId();

        List<User> users = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            users.add(userRepository.save(User.builder()
                    .email("racer" + i + "@seatpulse.com")
                    .passwordHash("$2a$10$dummyhashforintegrationtest000000000000000000")
                    .role(Role.USER)
                    .build()));
        }

        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);
        List<Throwable> unexpectedErrors = Collections.synchronizedList(new ArrayList<>());

        try (ExecutorService executor = Executors.newFixedThreadPool(threadCount)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threadCount; i++) {
                final Long userId = users.get(i).getId();
                futures.add(executor.submit(() -> {
                    readyLatch.countDown();
                    try {
                        startGate.await();
                        seatLockService.lockSeats(userId, new LockSeatsRequest(testShow.getId(), List.of(contestedSeatId)));
                        successCount.incrementAndGet();
                    } catch (ConflictException ex) {
                        conflictCount.incrementAndGet();
                    } catch (Throwable t) {
                        unexpectedErrors.add(t);
                    }
                }));
            }

            readyLatch.await();
            startGate.countDown();

            for (Future<?> future : futures) {
                future.get();
            }
        }

        assertThat(unexpectedErrors).isEmpty();
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(conflictCount.get()).isEqualTo(threadCount - 1);
        assertThat(bookingRepository.count()).isEqualTo(1L);

        ShowSeat updatedSeat = showSeatRepository.findById(contestedSeatId).orElseThrow();
        assertThat(updatedSeat.getStatus()).isEqualTo(SeatStatus.LOCKED);
        assertThat(updatedSeat.getLockedByUserId()).isNotNull();
    }

    @Test
    void oppositeOrderSeatSelection_completesWithoutDeadlock() throws Exception {
        Long seat1Id = showSeats.get(1).getId();
        Long seat2Id = showSeats.get(2).getId();

        User userA = userRepository.save(User.builder()
                .email("userA@seatpulse.com")
                .passwordHash("$2a$10$dummyhashforintegrationtest000000000000000000")
                .role(Role.USER)
                .build());
        User userB = userRepository.save(User.builder()
                .email("userB@seatpulse.com")
                .passwordHash("$2a$10$dummyhashforintegrationtest000000000000000000")
                .role(Role.USER)
                .build());

        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger(0);
        AtomicInteger conflicts = new AtomicInteger(0);
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<?> f1 = executor.submit(() -> {
                try {
                    startGate.await();
                    seatLockService.lockSeats(userA.getId(), new LockSeatsRequest(testShow.getId(), List.of(seat1Id, seat2Id)));
                    wins.incrementAndGet();
                } catch (ConflictException e) {
                    conflicts.incrementAndGet();
                } catch (Throwable t) {
                    errors.add(t);
                }
            });

            Future<?> f2 = executor.submit(() -> {
                try {
                    startGate.await();
                    seatLockService.lockSeats(userB.getId(), new LockSeatsRequest(testShow.getId(), List.of(seat2Id, seat1Id)));
                    wins.incrementAndGet();
                } catch (ConflictException e) {
                    conflicts.incrementAndGet();
                } catch (Throwable t) {
                    errors.add(t);
                }
            });

            startGate.countDown();
            f1.get();
            f2.get();
        }

        assertThat(errors).isEmpty();
        assertThat(wins.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(1);
    }

    @Test
    void fullBookingToIdempotentWebhookFlow_confirmsTicketOnce() {
        Long seatId = showSeats.get(3).getId();
        User buyer = userRepository.save(User.builder()
                .email("buyer@seatpulse.com")
                .passwordHash("$2a$10$dummyhashforintegrationtest000000000000000000")
                .role(Role.USER)
                .build());

        BookingResponse locked = seatLockService.lockSeats(
                buyer.getId(), new LockSeatsRequest(testShow.getId(), List.of(seatId)));
        PaymentOrderResponse order = paymentService.createPaymentOrder(buyer.getId(), locked.bookingRef());

        PaymentWebhookPayload webhook = new PaymentWebhookPayload(
                "evt_tc_1001",
                order.gatewayOrderId(),
                "pay_tc_9001",
                order.amount(),
                "CAPTURED"
        );

        String firstResult = paymentService.processWebhook(webhook);
        String duplicateResult = paymentService.processWebhook(webhook);

        assertThat(firstResult).startsWith("CONFIRMED:TKT-");
        assertThat(duplicateResult).isEqualTo("ALREADY_PROCESSED");

        ShowSeat bookedSeat = showSeatRepository.findById(seatId).orElseThrow();
        assertThat(bookedSeat.getStatus()).isEqualTo(SeatStatus.BOOKED);
        assertThat(bookedSeat.getLockedByUserId()).isNull();
    }
}