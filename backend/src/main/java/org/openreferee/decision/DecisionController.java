package org.openreferee.decision;

import jakarta.validation.Valid;
import java.util.List;
import org.openreferee.decision.DecisionDtos.DecisionDto;
import org.openreferee.decision.DecisionDtos.DecisionOptionsDto;
import org.openreferee.decision.DecisionDtos.DecisionRequest;
import org.openreferee.decision.DecisionDtos.LetterDto;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/submissions/{submissionId}")
public class DecisionController {

    private final DecisionService service;

    public DecisionController(DecisionService service) {
        this.service = service;
    }

    /** Decisions with their letters and the reviewers' comments to the authors. */
    @GetMapping("/decisions")
    public List<DecisionDto> listDecisions(@PathVariable long submissionId) {
        return service.list(submissionId);
    }

    @PostMapping("/decisions")
    @ResponseStatus(HttpStatus.CREATED)
    public DecisionDto recordDecision(@PathVariable long submissionId, @Valid @RequestBody DecisionRequest req) {
        return service.decide(submissionId, req.outcome(), req.letter());
    }

    @GetMapping("/decision-options")
    public DecisionOptionsDto getDecisionOptions(@PathVariable long submissionId) {
        return new DecisionOptionsDto(service.options(submissionId));
    }

    @GetMapping("/decision-letter")
    public LetterDto draftDecisionLetter(@PathVariable long submissionId, @RequestParam DecisionOutcome outcome) {
        return new LetterDto(service.draftLetter(submissionId, outcome));
    }
}
