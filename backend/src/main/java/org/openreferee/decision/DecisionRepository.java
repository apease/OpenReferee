package org.openreferee.decision;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DecisionRepository extends JpaRepository<Decision, Long> {

    List<Decision> findBySubmissionIdOrderByDecidedAtAsc(long submissionId);

    Optional<Decision> findBySubmissionIdAndReleasedAtIsNull(long submissionId);

    @Query("""
            select d from Decision d, Submission s
            where d.submissionId = s.id and s.venueId = :venueId and d.releasedAt is null
            order by d.decidedAt
            """)
    List<Decision> findPendingForVenue(@Param("venueId") long venueId);
}
