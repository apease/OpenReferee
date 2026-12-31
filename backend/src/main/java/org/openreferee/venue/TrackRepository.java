package org.openreferee.venue;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrackRepository extends JpaRepository<Track, Long> {

    List<Track> findByVenueIdOrderByNameAsc(long venueId);

    boolean existsByVenueId(long venueId);

    boolean existsByVenueIdAndNameIgnoreCase(long venueId, String name);
}
