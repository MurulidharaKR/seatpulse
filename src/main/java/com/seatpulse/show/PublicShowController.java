package com.seatpulse.show;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/shows")
@RequiredArgsConstructor
public class PublicShowController {

    private final ShowService showService;

    @GetMapping
    public ResponseEntity<List<ShowSummaryResponse>> listUpcomingShows() {
        return ResponseEntity.ok(showService.listUpcomingShows());
    }

    @GetMapping("/{showId}/seats")
    public ResponseEntity<List<ShowSeatResponse>> getShowSeatMap(@PathVariable Long showId) {
        return ResponseEntity.ok(showService.getShowSeatMap(showId));
    }
}