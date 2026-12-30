package org.openreferee.submission;

import java.util.List;
import java.util.Map;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.common.Errors;
import org.openreferee.security.AppUserPrincipal;
import org.openreferee.submission.SubmissionDtos.ConflictDto;
import org.openreferee.user.AppUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Declared conflicts of interest. Submitters name people who should not review their paper and see
 * only those; editors see and manage all of them, including conflicts reviewers declared.
 */
@Service
public class ConflictService {

    private final ConflictRepository conflicts;
    private final SubmissionService submissions;
    private final SubmissionAccess submissionAccess;
    private final AuditService audit;

    public ConflictService(
            ConflictRepository conflicts,
            SubmissionService submissions,
            SubmissionAccess submissionAccess,
            AuditService audit) {
        this.conflicts = conflicts;
        this.submissions = submissions;
        this.submissionAccess = submissionAccess;
        this.audit = audit;
    }

    @Transactional
    public List<ConflictDto> list(long submissionId) {
        Submission s = submissions.get(submissionId);
        AppUserPrincipal user = submissionAccess.requireViewer(s, "view conflicts of");
        boolean ownerView = submissionAccess.isOwner(s, user);
        return conflicts.findBySubmissionIdOrderByCreatedAtAsc(submissionId).stream()
                .filter(c -> !ownerView || c.getSource() == ConflictSource.AUTHOR)
                .map(ConflictDto::of)
                .toList();
    }

    @Transactional
    public ConflictDto declare(long submissionId, String email, String reason) {
        Submission s = submissions.get(submissionId);
        AppUserPrincipal user = submissionAccess.requireViewer(s, "declare a conflict on");
        ConflictSource source = submissionAccess.isOwner(s, user) ? ConflictSource.AUTHOR : ConflictSource.EDITOR;
        return ConflictDto.of(record(s, email, source, reason, user.id()));
    }

    /** Records a conflict unless one already exists for this email; returns the conflict either way. */
    @Transactional
    public Conflict record(Submission s, String email, ConflictSource source, String reason, Long createdBy) {
        String normalized = AppUser.normalizeEmail(email);
        return conflicts.findBySubmissionIdOrderByCreatedAtAsc(s.getId()).stream()
                .filter(c -> c.getEmail().equals(normalized))
                .findFirst()
                .orElseGet(() -> {
                    Conflict c = conflicts.save(new Conflict(s.getId(), normalized, source, reason, createdBy));
                    audit.record(AuditAction.CONFLICT_DECLARED, s.getVenueId(), "SUBMISSION", s.getId(),
                            Map.of("source", source));
                    return c;
                });
    }

    /** Removes a conflict. Submitters may remove the ones they named; editors any. */
    @Transactional
    public void remove(long submissionId, long conflictId) {
        Submission s = submissions.get(submissionId);
        AppUserPrincipal user = submissionAccess.requireViewer(s, "remove a conflict on");
        Conflict c = conflicts.findById(conflictId)
                .filter(x -> x.getSubmissionId() == submissionId)
                .orElseThrow(() -> Errors.notFound("Conflict"));
        if (submissionAccess.isOwner(s, user) && c.getSource() != ConflictSource.AUTHOR) {
            throw Errors.notFound("Conflict");
        }
        conflicts.delete(c);
        audit.record(AuditAction.CONFLICT_REMOVED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("source", c.getSource()));
    }
}
