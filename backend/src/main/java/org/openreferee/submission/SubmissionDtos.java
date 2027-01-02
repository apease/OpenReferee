package org.openreferee.submission;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import org.openreferee.venue.TrackDtos.TrackDto;
import org.openreferee.venue.VenueDto;

/** Request and response bodies for submissions. */
public final class SubmissionDtos {

    private SubmissionDtos() {}

    public record AuthorInput(
            @NotBlank @Size(max = 300) String name,
            @Email @Size(max = 320) String email,
            @Size(max = 500) String affiliation,
            Boolean corresponding) {}

    /** The editable content of a submission. Completeness is checked only when it is submitted. */
    public record SubmissionRequest(
            @NotBlank @Size(max = 500) String title,
            @Size(max = 10000) String abstractText,
            @Size(max = 20) List<@Size(max = 100) String> keywords,
            @NotNull @Size(max = 50) List<@Valid AuthorInput> authors,
            @Size(max = 50000) String responseToReviewers,
            Long trackId) {}

    public record AuthorDto(
            String name, @Schema(nullable = true) String email, String affiliation, boolean corresponding) {

        public static AuthorDto of(Author a) {
            return new AuthorDto(a.getName(), a.getEmail(), a.getAffiliation(), a.isCorresponding());
        }
    }

    public record PaperVersionDto(
            int versionNo,
            String title,
            String abstractText,
            List<String> keywords,
            String responseToReviewers,
            @Schema(nullable = true) String fileName,
            @Schema(nullable = true) Long fileSize,
            @Schema(nullable = true) String fileSha256,
            Instant createdAt,
            @Schema(nullable = true) Instant submittedAt) {

        static PaperVersionDto of(PaperVersion v) {
            return new PaperVersionDto(v.getVersionNo(), v.getTitle(), v.getAbstractText(), v.getKeywords(),
                    v.getResponseToReviewers(), v.getFileName(), v.getFileSize(), v.getFileSha256(), v.getCreatedAt(), v.getSubmittedAt());
        }
    }

    public record ConflictRequest(@NotBlank @Email @Size(max = 320) String email, @Size(max = 1000) String reason) {}

    public record ConflictDto(long id, String email, ConflictSource source, String reason, Instant createdAt) {

        static ConflictDto of(Conflict c) {
            return new ConflictDto(c.getId(), c.getEmail(), c.getSource(), c.getReason(), c.getCreatedAt());
        }
    }

    /** What the current user may do with a submission, so the client need not repeat the rules. */
    public record SubmissionPermissionsDto(
            boolean editContent,
            boolean uploadFile,
            boolean submit,
            boolean delete,
            boolean startScreening,
            boolean handle,
            boolean uploadFinal) {}

    /** The final version of an accepted paper, once the submitter has started it. */
    public record FinalVersionDto(
            @Schema(nullable = true) String fileName,
            @Schema(nullable = true) Long fileSize,
            @Schema(nullable = true) String fileSha256,
            @Schema(nullable = true) String sourceName,
            @Schema(nullable = true) Long sourceSize,
            @Schema(nullable = true) String sourceSha256,
            @Schema(nullable = true) Integer sourceFiles,
            @Schema(nullable = true) Instant submittedAt) {

        static FinalVersionDto of(FinalVersion f) {
            return new FinalVersionDto(f.getFileName(), f.getFileSize(), f.getFileSha256(), f.getSourceName(),
                    f.getSourceSize(), f.getSourceSha256(), f.getSourceFiles(), f.getSubmittedAt());
        }
    }

    public record SubmissionDto(
            long id,
            VenueDto venue,
            @Schema(nullable = true) TrackDto track,
            SubmissionStatus status,
            int currentVersion,
            long submitterId,
            String submitterName,
            String submitterEmail,
            Instant createdAt,
            @Schema(nullable = true) Instant submittedAt,
            List<AuthorDto> authors,
            List<PaperVersionDto> versions,
            @Schema(nullable = true) FinalVersionDto finalVersion,
            SubmissionPermissionsDto permissions) {}

    public record SubmissionSummaryDto(
            long id,
            long venueId,
            String venueName,
            @Schema(nullable = true) Long trackId,
            @Schema(nullable = true) String trackName,
            String title,
            SubmissionStatus status,
            int currentVersion,
            String submitterName,
            List<String> authorNames,
            Instant createdAt,
            @Schema(nullable = true) Instant submittedAt) {}
}
