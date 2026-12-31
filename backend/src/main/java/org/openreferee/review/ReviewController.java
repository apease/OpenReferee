package org.openreferee.review;

import jakarta.validation.Valid;
import java.util.List;
import org.openreferee.review.ReviewDtos.AssignmentSummaryDto;
import org.openreferee.review.ReviewDtos.DeadlineRequest;
import org.openreferee.review.ReviewDtos.DeclineRequest;
import org.openreferee.review.ReviewDtos.EditorAssignmentDto;
import org.openreferee.review.ReviewDtos.InviteRequest;
import org.openreferee.review.ReviewDtos.ReviewRequest;
import org.openreferee.review.ReviewDtos.ReviewerAssignmentDto;
import org.openreferee.review.ReviewDtos.RoundsDto;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReviewController {

    private final ReviewService service;
    private final BulkAssignmentService bulk;

    public ReviewController(ReviewService service, BulkAssignmentService bulk) {
        this.service = service;
        this.bulk = bulk;
    }

    /**
     * Plans, and with {@code apply} makes, reviewer assignments across many papers in a venue,
     * balancing reviewers' loads and respecting conflicts of interest.
     */
    @PostMapping("/api/venues/{venueId}/bulk-assignments")
    public BulkAssignmentDtos.BulkAssignmentDto assignReviewersInBulk(
            @PathVariable long venueId, @Valid @RequestBody BulkAssignmentDtos.BulkAssignmentRequest req) {
        return bulk.assign(venueId, req);
    }

    /** The paper's review rounds as its editors see them, with submitted reviews. */
    @GetMapping("/api/submissions/{submissionId}/rounds")
    public RoundsDto listReviewRounds(@PathVariable long submissionId) {
        return service.rounds(submissionId);
    }

    /** Sends the paper to review, opening a round for its current version. */
    @PostMapping("/api/submissions/{submissionId}/rounds")
    @ResponseStatus(HttpStatus.CREATED)
    public RoundsDto startReviewRound(@PathVariable long submissionId) {
        return service.startRound(submissionId);
    }

    /** Ends the open round, cancelling outstanding invitations, and moves the paper to decision. */
    @PostMapping("/api/submissions/{submissionId}/rounds/close")
    public RoundsDto closeReviewRound(@PathVariable long submissionId) {
        return service.closeRound(submissionId);
    }

    @PostMapping("/api/rounds/{roundId}/assignments")
    @ResponseStatus(HttpStatus.CREATED)
    public EditorAssignmentDto inviteReviewer(@PathVariable long roundId, @Valid @RequestBody InviteRequest req) {
        return service.invite(roundId, req.email(), req.dueAt());
    }

    @PostMapping("/api/assignments/{assignmentId}/cancel")
    public EditorAssignmentDto cancelInvitation(@PathVariable long assignmentId) {
        return service.cancel(assignmentId);
    }

    @PatchMapping("/api/assignments/{assignmentId}/deadline")
    public EditorAssignmentDto changeReviewDeadline(
            @PathVariable long assignmentId, @Valid @RequestBody DeadlineRequest req) {
        return service.changeDeadline(assignmentId, req.dueAt());
    }

    /** The current user's review invitations and reviews. */
    @GetMapping("/api/assignments/mine")
    public List<AssignmentSummaryDto> listMyAssignments() {
        return service.mine();
    }

    @GetMapping("/api/assignments/{assignmentId}")
    public ReviewerAssignmentDto getAssignment(@PathVariable long assignmentId) {
        return service.view(assignmentId);
    }

    @PostMapping("/api/assignments/{assignmentId}/accept")
    public ReviewerAssignmentDto acceptInvitation(@PathVariable long assignmentId) {
        return service.accept(assignmentId);
    }

    @PostMapping("/api/assignments/{assignmentId}/decline")
    public ReviewerAssignmentDto declineInvitation(
            @PathVariable long assignmentId, @Valid @RequestBody DeclineRequest req) {
        return service.decline(assignmentId, req.reason(), Boolean.TRUE.equals(req.conflict()));
    }

    @PutMapping("/api/assignments/{assignmentId}/review")
    public ReviewerAssignmentDto saveReview(@PathVariable long assignmentId, @Valid @RequestBody ReviewRequest req) {
        return service.saveReview(assignmentId, req);
    }

    @PostMapping("/api/assignments/{assignmentId}/review/submit")
    public ReviewerAssignmentDto submitReview(@PathVariable long assignmentId) {
        return service.submitReview(assignmentId);
    }
}
