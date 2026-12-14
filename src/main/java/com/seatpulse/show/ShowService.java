package com.seatpulse.show;

import com.seatpulse.common.exception.BusinessRuleException;
import com.seatpulse.common.exception.ResourceNotFoundException;
import com.seatpulse.venue.Venue;
import com.seatpulse.venue.VenueSeat;
import com.seatpulse.venue.VenueSeatRepository;
import com.seatpulse.venue.VenueService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ShowService {

    private final ShowRepository showRepository;
    private final ShowSeatRepository showSeatRepository;
    private final VenueService venueService;
    private final VenueSeatRepository venueSeatRepository;

    @Transactional
    public ShowSummaryResponse createShowAndGenerateSeats(CreateShowRequest request) {
        Venue venue = venueService.getVenueOrThrow(request.venueId());
        List<VenueSeat> physicalSeats = venueSeatRepository.findByVenueIdOrderByRowLabelAscSeatNumberAsc(venue.getId());

        if (physicalSeats.isEmpty()) {
            throw new BusinessRuleException("Cannot schedule a show for a venue with zero seats");
        }

        int holdSeconds = request.holdDurationSeconds() != null ? request.holdDurationSeconds() : 420;

        Show show = showRepository.save(
                Show.builder()
                        .title(request.title().trim())
                        .venue(venue)
                        .startsAt(request.startsAt())
                        .holdDurationSeconds(holdSeconds)
                        .build()
        );

        List<ShowSeat> showSeats = physicalSeats.stream().map(vs -> {
            BigDecimal price = request.tierPrices().get(vs.getTier());
            if (price == null) {
                throw new BusinessRuleException("Missing price configuration for seat tier: " + vs.getTier());
            }
            return ShowSeat.builder()
                    .show(show)
                    .venueSeat(vs)
                    .price(price)
                    .status(SeatStatus.AVAILABLE)
                    .build();
        }).toList();

        showSeatRepository.saveAll(showSeats);

        return new ShowSummaryResponse(
                show.getId(),
                show.getTitle(),
                venue.getId(),
                venue.getName(),
                venue.getCity(),
                show.getStartsAt(),
                show.getHoldDurationSeconds(),
                showSeats.size()
        );
    }

    @Transactional(readOnly = true)
    public List<ShowSummaryResponse> listUpcomingShows() {
        return showRepository.findUpcomingShowsWithVenue(Instant.now()).stream()
                .map(s -> new ShowSummaryResponse(
                        s.getId(),
                        s.getTitle(),
                        s.getVenue().getId(),
                        s.getVenue().getName(),
                        s.getVenue().getCity(),
                        s.getStartsAt(),
                        s.getHoldDurationSeconds(),
                        0
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ShowSeatResponse> getShowSeatMap(Long showId) {
        if (!showRepository.existsById(showId)) {
            throw new ResourceNotFoundException("Show not found with id: " + showId);
        }

        Instant now = Instant.now();
        return showSeatRepository.findSeatMapByShowId(showId).stream()
                .map(ss -> {
                    boolean isExpiredLock = ss.getStatus() == SeatStatus.LOCKED
                            && ss.getLockedUntil() != null
                            && ss.getLockedUntil().isBefore(now);

                    SeatStatus effectiveStatus = isExpiredLock ? SeatStatus.AVAILABLE : ss.getStatus();
                    Instant effectiveLockedUntil = isExpiredLock ? null : ss.getLockedUntil();

                    return new ShowSeatResponse(
                            ss.getId(),
                            ss.getVenueSeat().getRowLabel(),
                            ss.getVenueSeat().getSeatNumber(),
                            ss.getVenueSeat().getTier(),
                            ss.getPrice(),
                            effectiveStatus,
                            effectiveLockedUntil
                    );
                })
                .toList();
    }
}