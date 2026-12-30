package org.openreferee.submission;

import org.openreferee.review.ReviewAssignmentRepository;
import org.openreferee.security.AccessService;
import org.openreferee.security.AppUserPrincipal;
import java.util.List;
import org.openreferee.user.AppUser;
import org.openreferee.user.AppUserRepository;
import org.openreferee.venue.RoleAssignment;
import org.openreferee.venue.RoleAssignmentRepository;
import org.openreferee.venue.VenueRole;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

/**
 * Access rules for submissions. The submitter owns a submission; the venue's editors handle it once
 * submitted, but never a paper they have a conflict of interest with: one they submitted, are
 * listed as an author of, or have a declared conflict with.
 */
@Service
public class SubmissionAccess {

    private final AccessService access;
    private final AuthorRepository authors;
    private final ConflictRepository conflicts;
    private final ReviewAssignmentRepository assignments;
    private final RoleAssignmentRepository roles;
    private final AppUserRepository users;

    public SubmissionAccess(
            AccessService access,
            AuthorRepository authors,
            ConflictRepository conflicts,
            ReviewAssignmentRepository assignments,
            RoleAssignmentRepository roles,
            AppUserRepository users) {
        this.access = access;
        this.authors = authors;
        this.conflicts = conflicts;
        this.assignments = assignments;
        this.roles = roles;
        this.users = users;
    }

    /** The venue's enabled editors who may handle this submission, leaving out anyone conflicted. */
    public List<AppUser> handlingEditors(Submission s) {
        var ids = roles.findByVenueIdAndRole(s.getVenueId(), VenueRole.EDITOR).stream()
                .map(RoleAssignment::getUserId)
                .toList();
        return users.findAllById(ids).stream()
                .filter(AppUser::isEnabled)
                .filter(u -> !hasConflict(s, u.getId(), u.getEmail()))
                .toList();
    }

    public boolean isOwner(Submission s, AppUserPrincipal user) {
        return s.getSubmitterId() == user.id();
    }

    /** True if the user submitted the paper, is listed as an author, or has a declared conflict. */
    public boolean hasConflict(Submission s, AppUserPrincipal user) {
        return hasConflict(s, user.id(), user.email());
    }

    public boolean hasConflict(Submission s, long userId, String email) {
        return s.getSubmitterId() == userId
                || authors.existsBySubmissionIdAndEmail(s.getId(), email)
                || conflicts.existsBySubmissionIdAndEmail(s.getId(), email);
    }

    /** True if the user may act as an editor on this submission, without logging an override. */
    public boolean mayEdit(Submission s, AppUserPrincipal user) {
        return s.getStatus() != SubmissionStatus.DRAFT
                && !hasConflict(s, user)
                && (user.systemAdmin() || access.hasVenueRole(user.id(), s.getVenueId(), VenueRole.EDITOR));
    }

    public AppUserPrincipal requireOwner(Submission s) {
        AppUserPrincipal user = access.currentUser();
        if (!isOwner(s, user)) {
            throw new AccessDeniedException("Only the submitter may do this");
        }
        return user;
    }

    /**
     * Requires the current user to handle the submission as an editor. Drafts are private to the
     * submitter, and conflicts of interest bar everyone, administrators included. An administrator
     * who is not an editor of the venue is let through and the override is logged.
     */
    public AppUserPrincipal requireEditor(Submission s, String purpose) {
        AppUserPrincipal user = access.currentUser();
        if (s.getStatus() == SubmissionStatus.DRAFT) {
            throw new AccessDeniedException("Drafts are visible only to their submitter");
        }
        if (hasConflict(s, user)) {
            throw new AccessDeniedException("Conflict of interest: you are an author of this paper");
        }
        return access.requireVenueRole(s.getVenueId(), purpose + " submission " + s.getId(), VenueRole.EDITOR);
    }

    /**
     * Requires the current user to be the submitter, a reviewer who has accepted a round of this
     * version, or an editor who may handle the paper.
     */
    public AppUserPrincipal requireFileAccess(Submission s, int versionNo) {
        AppUserPrincipal user = access.currentUser();
        if (isOwner(s, user) || assignments.hasAcceptedForVersion(s.getId(), versionNo, user.id())) {
            return user;
        }
        return requireEditor(s, "download");
    }

    /** Requires the current user to be the submitter or an editor who may handle it. */
    public AppUserPrincipal requireViewer(Submission s, String purpose) {
        AppUserPrincipal user = access.currentUser();
        if (isOwner(s, user)) {
            return user;
        }
        return requireEditor(s, purpose);
    }
}
