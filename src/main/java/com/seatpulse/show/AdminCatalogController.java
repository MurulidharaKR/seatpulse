package com.seatpulse.show;

import com.seatpulse.venue.CreateVenueRequest;
import com.seatpulse.venue.VenueResponse;
import com.seatpulse.venue.VenueService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminCatalogController {

    private final VenueService venueService;
    private final ShowService showService;

    @PostMapping("/venues")
    public ResponseEntity<VenueResponse> createVenue(@Valid @RequestBody CreateVenueRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(venueService.createVenueWithLayout(request));
    }

    @PostMapping("/shows")
    public ResponseEntity<ShowSummaryResponse> createShow(@Valid @RequestBody CreateShowRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(showService.createShowAndGenerateSeats(request));
    }
}