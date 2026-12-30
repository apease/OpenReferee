package org.openreferee.submission;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaperVersionRepository extends JpaRepository<PaperVersion, Long> {

    List<PaperVersion> findBySubmissionIdOrderByVersionNoAsc(long submissionId);

    Optional<PaperVersion> findBySubmissionIdAndVersionNo(long submissionId, int versionNo);

    List<PaperVersion> findBySubmissionIdIn(Collection<Long> submissionIds);
}
