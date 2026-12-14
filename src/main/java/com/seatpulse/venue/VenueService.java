package com.seatpulse.venue;

import com.seatpulse.common.exception.BusinessRuleException;
import com.seatpulse.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class VenueService {

    private final VenueRepository venueRepository;
    private final VenueSeatRepository venueSeatRepository;

    @Transactional
    public VenueResponse createVenueWithLayout(CreateVenueRequest request) {
        Venue venue = venueRepository.save(
                Venue.builder()
                        .name(request.name().trim())
                        .city(request.city().trim())
                        .build()
        );

        Set<String> seenRows = new HashSet<>();
        List<VenueSeat> seatsToSave = new ArrayList<>();

        for (CreateVenueRequest.RowConfig row : request.rows()) {
            String normalizedRow = row.rowLabel().trim().toUpperCase();
            if (!seenRows.add(normalizedRow)) {
                throw new BusinessRuleException("Duplicate row label in venue layout: " + normalizedRow);
            }

            for (int seatNum = 1; seatNum <= row.seatCount(); seatNum++) {
                seatsToSave.add(VenueSeat.builder()
                        .venue(venue)
                        .rowLabel(normalizedRow)
                        .seatNumber(seatNum)
                        .tier(row.tier())
                        .build());
            }
        }

        venueSeatRepository.saveAll(seatsToSave);
        return new VenueResponse(venue.getId(), venue.getName(), venue.getCity(), seatsToSave.size());
    }

    @Transactional(readOnly = true)
    public Venue getVenueOrThrow(Long venueId) {
        return venueRepository.findById(venueId)
                .orElseThrow(() -> new ResourceNotFoundException("Venue not found with id: " + venueId));
    }
}