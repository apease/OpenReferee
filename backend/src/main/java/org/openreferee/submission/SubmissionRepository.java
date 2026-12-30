package org.openreferee.submission;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubmissionRepository extends JpaRepository<Submission, Long> {

    List<Submission> findBySubmitterIdOrderByCreatedAtDesc(long submitterId);

    List<Submission> findByVenueIdAndStatusInOrderBySubmittedAtDesc(long venueId, Collection<SubmissionStatus> statuses);
}
