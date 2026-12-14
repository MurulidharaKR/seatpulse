package com.seatpulse.show;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface ShowSeatRepository extends JpaRepository<ShowSeat, Long> {

    @Query("""
        SELECT ss FROM ShowSeat ss
        JOIN FETCH ss.venueSeat vs
        WHERE ss.show.id = :showId
        ORDER BY vs.rowLabel ASC, vs.seatNumber ASC
    """)
    List<ShowSeat> findSeatMapByShowId(@Param("showId") Long showId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT ss FROM ShowSeat ss
        WHERE ss.show.id = :showId AND ss.id IN :seatIds
        ORDER BY ss.id ASC
    """)
    List<ShowSeat> findAllByIdForUpdate(@Param("showId") Long showId, @Param("seatIds") List<Long> seatIds);

    @Query("""
        SELECT ss FROM ShowSeat ss
        WHERE ss.status = com.seatpulse.show.SeatStatus.LOCKED
          AND ss.lockedUntil < :now
    """)
    List<ShowSeat> findExpiredLockedSeats(@Param("now") Instant now);
}