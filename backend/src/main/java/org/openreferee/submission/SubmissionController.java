package org.openreferee.submission;

import jakarta.validation.Valid;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.openreferee.submission.SubmissionDtos.ConflictDto;
import org.openreferee.submission.SubmissionDtos.ConflictRequest;
import org.openreferee.submission.SubmissionDtos.SubmissionDto;
import org.openreferee.submission.SubmissionDtos.SubmissionRequest;
import org.openreferee.submission.SubmissionDtos.SubmissionSummaryDto;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class SubmissionController {

    private final SubmissionService service;
    private final ConflictService conflicts;
    private final FinalVersionService finals;

    public SubmissionController(SubmissionService service, ConflictService conflicts, FinalVersionService finals) {
        this.service = service;
        this.conflicts = conflicts;
        this.finals = finals;
    }

    /** Conflicts of interest. Submitters see only the ones they named. */
    @GetMapping("/api/submissions/{submissionId}/conflicts")
    public List<ConflictDto> listConflicts(@PathVariable long submissionId) {
        return conflicts.list(submissionId);
    }

    @PostMapping("/api/submissions/{submissionId}/conflicts")
    @ResponseStatus(HttpStatus.CREATED)
    public ConflictDto declareConflict(@PathVariable long submissionId, @Valid @RequestBody ConflictRequest req) {
        return conflicts.declare(submissionId, req.email(), req.reason());
    }

    @DeleteMapping("/api/submissions/{submissionId}/conflicts/{conflictId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeConflict(@PathVariable long submissionId, @PathVariable long conflictId) {
        conflicts.remove(submissionId, conflictId);
    }

    @PostMapping("/api/venues/{venueId}/submissions")
    @ResponseStatus(HttpStatus.CREATED)
    public SubmissionDto createSubmission(@PathVariable long venueId, @Valid @RequestBody SubmissionRequest req) {
        return service.view(service.create(venueId, req).getId());
    }

    /** The venue's submissions for its editors, optionally limited to one status or track. */
    @GetMapping("/api/venues/{venueId}/submissions")
    public List<SubmissionSummaryDto> listVenueSubmissions(
            @PathVariable long venueId,
            @RequestParam(required = false) SubmissionStatus status,
            @RequestParam(required = false) Long trackId) {
        return service.forVenue(venueId, status, trackId);
    }

    @GetMapping("/api/submissions/mine")
    public List<SubmissionSummaryDto> listMySubmissions() {
        return service.mine();
    }

    @GetMapping("/api/submissions/{submissionId}")
    public SubmissionDto getSubmission(@PathVariable long submissionId) {
        return service.view(submissionId);
    }

    @PutMapping("/api/submissions/{submissionId}")
    public SubmissionDto updateSubmission(
            @PathVariable long submissionId, @Valid @RequestBody SubmissionRequest req) {
        service.update(submissionId, req);
        return service.view(submissionId);
    }

    @DeleteMapping("/api/submissions/{submissionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSubmission(@PathVariable long submissionId) {
        service.deleteDraft(submissionId);
    }

    @PostMapping(value = "/api/submissions/{submissionId}/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SubmissionDto uploadSubmissionFile(
            @PathVariable long submissionId, @RequestPart("file") MultipartFile file) throws IOException {
        service.uploadFile(submissionId, file);
        return service.view(submissionId);
    }

    @PostMapping("/api/submissions/{submissionId}/submit")
    public SubmissionDto submitSubmission(@PathVariable long submissionId) {
        service.submit(submissionId);
        return service.view(submissionId);
    }

    @PostMapping("/api/submissions/{submissionId}/screening")
    public SubmissionDto startScreening(@PathVariable long submissionId) {
        service.startScreening(submissionId);
        return service.view(submissionId);
    }

    /**
     * Downloads a version's PDF under a neutral file name, since the uploaded name may identify
     * the authors.
     */
    @GetMapping(value = "/api/submissions/{submissionId}/versions/{versionNo}/file",
            produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<InputStreamResource> downloadSubmissionFile(
            @PathVariable long submissionId, @PathVariable int versionNo) {
        InputStream in = service.openFile(submissionId, versionNo);
        String name = "submission-%d-v%d.pdf".formatted(submissionId, versionNo);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(in));
    }

    /** Uploads the final PDF of an accepted paper. */
    @PostMapping(value = "/api/submissions/{submissionId}/final/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SubmissionDto uploadFinalFile(
            @PathVariable long submissionId, @RequestPart("file") MultipartFile file) throws IOException {
        finals.uploadFile(submissionId, file);
        return service.view(submissionId);
    }

    /** Uploads the LaTeX sources of an accepted paper as one .zip or .tar.gz archive. */
    @PostMapping(value = "/api/submissions/{submissionId}/final/source", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SubmissionDto uploadFinalSource(
            @PathVariable long submissionId, @RequestPart("file") MultipartFile file) throws IOException {
        finals.uploadSource(submissionId, file);
        return service.view(submissionId);
    }

    @PostMapping("/api/submissions/{submissionId}/final/submit")
    public SubmissionDto submitFinalVersion(@PathVariable long submissionId) throws IOException {
        finals.submit(submissionId);
        return service.view(submissionId);
    }

    @GetMapping(value = "/api/submissions/{submissionId}/final/file", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<InputStreamResource> downloadFinalFile(@PathVariable long submissionId) {
        return attachment(finals.openFile(submissionId), MediaType.APPLICATION_PDF,
                "submission-%d-final.pdf".formatted(submissionId));
    }

    @GetMapping(value = "/api/submissions/{submissionId}/final/source", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public ResponseEntity<InputStreamResource> downloadFinalSource(@PathVariable long submissionId) {
        InputStream in = finals.openSource(submissionId);
        return attachment(in, MediaType.APPLICATION_OCTET_STREAM,
                "submission-%d-source.%s".formatted(submissionId, finals.sourceExtension(submissionId)));
    }

    private static ResponseEntity<InputStreamResource> attachment(InputStream in, MediaType type, String name) {
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(in));
    }
}
