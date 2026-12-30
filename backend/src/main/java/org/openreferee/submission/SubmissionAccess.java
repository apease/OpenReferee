package org.openreferee.submission;

import org.openreferee.security.AccessService;
import org.openreferee.security.AppUserPrincipal;
import org.openreferee.venue.VenueRole;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

/**
 * Access rules for submissions. The submitter owns a submission; the venue's editors handle it once
 * submitted, but never a paper they submitted or are listed as an author of.
 */
@Service
public class SubmissionAccess {

    private final AccessService access;
    private final AuthorRepository authors;

    public SubmissionAccess(AccessService access, AuthorRepository authors) {
        this.access = access;
        this.authors = authors;
    }

    public boolean isOwner(Submission s, AppUserPrincipal user) {
        return s.getSubmitterId() == user.id();
    }

    /** True if the user submitted the paper or is listed as one of its authors. */
    public boolean hasConflict(Submission s, AppUserPrincipal user) {
        return isOwner(s, user) || authors.existsBySubmissionIdAndEmail(s.getId(), user.email());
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

    /** Requires the current user to be the submitter or an editor who may handle it. */
    public AppUserPrincipal requireViewer(Submission s, String purpose) {
        AppUserPrincipal user = access.currentUser();
        if (isOwner(s, user)) {
            return user;
        }
        return requireEditor(s, purpose);
    }
}
