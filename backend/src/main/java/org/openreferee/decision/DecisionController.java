package org.openreferee.decision;

import jakarta.validation.Valid;
import java.util.List;
import org.openreferee.decision.DecisionDtos.DecisionDto;
import org.openreferee.decision.DecisionDtos.DecisionOptionsDto;
import org.openreferee.decision.DecisionDtos.DecisionRequest;
import org.openreferee.decision.DecisionDtos.LetterDto;
import org.openreferee.decision.DecisionDtos.PendingDecisionDto;
import org.openreferee.decision.DecisionDtos.ReleaseRequest;
import org.openreferee.decision.DecisionDtos.ReleaseResultDto;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DecisionController {

    private final DecisionService service;

    public DecisionController(DecisionService service) {
        this.service = service;
    }

    /** Decisions with their letters and the reviewers' comments to the authors. */
    @GetMapping("/api/submissions/{submissionId}/decisions")
    public List<DecisionDto> listDecisions(@PathVariable long submissionId) {
        return service.list(submissionId);
    }

    @PostMapping("/api/submissions/{submissionId}/decisions")
    @ResponseStatus(HttpStatus.CREATED)
    public DecisionDto recordDecision(@PathVariable long submissionId, @Valid @RequestBody DecisionRequest req) {
        return service.decide(submissionId, req.outcome(), req.letter());
    }

    @GetMapping("/api/submissions/{submissionId}/decision-options")
    public DecisionOptionsDto getDecisionOptions(@PathVariable long submissionId) {
        return service.options(submissionId);
    }

    /** Changes a decision awaiting release. */
    @PutMapping("/api/decisions/{decisionId}")
    public DecisionDto reviseDecision(@PathVariable long decisionId, @Valid @RequestBody DecisionRequest req) {
        return service.revise(decisionId, req.outcome(), req.letter());
    }

    @GetMapping("/api/venues/{venueId}/decisions/pending")
    public List<PendingDecisionDto> listPendingDecisions(@PathVariable long venueId) {
        return service.pending(venueId);
    }

    @PostMapping("/api/venues/{venueId}/decisions/release")
    public ReleaseResultDto releaseDecisions(@PathVariable long venueId, @RequestBody ReleaseRequest req) {
        return service.release(venueId, req);
    }

    @GetMapping("/api/submissions/{submissionId}/decision-letter")
    public LetterDto draftDecisionLetter(@PathVariable long submissionId, @RequestParam DecisionOutcome outcome) {
        return new LetterDto(service.draftLetter(submissionId, outcome));
    }
}
