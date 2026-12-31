package org.openreferee.report;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.openreferee.report.ReportDtos.SystemReportDto;
import org.openreferee.report.ReportDtos.VenueReportDto;
import org.openreferee.submission.SubmissionDtos.SubmissionSummaryDto;
import org.openreferee.submission.SubmissionService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReportController {

    private final ReportService reports;
    private final SubmissionService submissions;

    public ReportController(ReportService reports, SubmissionService submissions) {
        this.reports = reports;
        this.submissions = submissions;
    }

    @GetMapping("/api/admin/report")
    public SystemReportDto getSystemReport() {
        return reports.systemReport();
    }

    @PostMapping("/api/admin/mail/{notificationId}/retry")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retryFailedMail(@PathVariable long notificationId) {
        reports.retryMail(notificationId);
    }

    /** Figures for one venue, for its editors and administrators. */
    @GetMapping("/api/venues/{venueId}/report")
    public VenueReportDto getVenueReport(@PathVariable long venueId) {
        return reports.venueReport(venueId);
    }

    /**
     * The venue's submissions as CSV, as its editors see them: drafts and papers the editor is
     * conflicted with are left out.
     */
    @GetMapping(value = "/api/venues/{venueId}/submissions/export", produces = "text/csv")
    public ResponseEntity<byte[]> exportVenueSubmissions(@PathVariable long venueId) {
        List<SubmissionSummaryDto> rows = submissions.forVenue(venueId, null, null);
        StringBuilder csv = new StringBuilder("id,title,track,status,version,authors,submitted_at\r\n");
        for (SubmissionSummaryDto s : rows) {
            csv.append(String.join(",", List.of(
                    String.valueOf(s.id()),
                    cell(s.title()),
                    cell(s.trackName()),
                    s.status().name(),
                    String.valueOf(s.currentVersion()),
                    cell(String.join("; ", s.authorNames())),
                    s.submittedAt() == null ? "" : s.submittedAt().toString())))
                    .append("\r\n");
        }
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("venue-" + venueId + "-submissions.csv").build().toString())
                .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Quotes a CSV cell. A leading =, +, - or @ is prefixed with an apostrophe so spreadsheet programs
     * do not run author-supplied text as a formula.
     */
    static String cell(String value) {
        if (value == null) return "";
        String v = value.matches("^[=+\\-@\\t\\r].*") ? "'" + value : value;
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }

}
