package org.openreferee.submission;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConflictRepository extends JpaRepository<Conflict, Long> {

    boolean existsBySubmissionIdAndEmail(long submissionId, String email);

    List<Conflict> findBySubmissionIdOrderByCreatedAtAsc(long submissionId);
}
