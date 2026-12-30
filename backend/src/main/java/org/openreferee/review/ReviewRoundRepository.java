package org.openreferee.review;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewRoundRepository extends JpaRepository<ReviewRound, Long> {

    List<ReviewRound> findBySubmissionIdOrderByRoundNoAsc(long submissionId);

    Optional<ReviewRound> findBySubmissionIdAndClosedAtIsNull(long submissionId);

    long countBySubmissionId(long submissionId);
}
