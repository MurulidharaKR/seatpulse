package com.seatpulse.show;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.time.Instant;
import java.util.List;

public interface ShowRepository extends JpaRepository<Show, Long> {

    @Query("SELECT s FROM Show s JOIN FETCH s.venue WHERE s.startsAt > :now ORDER BY s.startsAt ASC")
    List<Show> findUpcomingShowsWithVenue(Instant now);
}