package org.openreferee.decision;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DecisionRepository extends JpaRepository<Decision, Long> {

    List<Decision> findBySubmissionIdOrderByDecidedAtAsc(long submissionId);
}
