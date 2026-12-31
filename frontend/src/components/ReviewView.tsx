import type { Schemas } from "../api/client";
import { RECOMMENDATION_LABELS, formatDate } from "../labels";

/** A submitted review, laid out for reading. Confidential comments appear only when given. */
export function ReviewView({
  review,
  criteria,
  headingLevel = 4,
}: {
  review: Schemas["ReviewDto"];
  criteria: Schemas["ReviewCriterion"][];
  /** The level of the section headings, one below the heading the review sits under. */
  headingLevel?: 3 | 4;
}) {
  const H = headingLevel === 3 ? "h3" : "h4";
  return (
    <div className="review">
      <table className="scores">
        <tbody>
          {criteria.map((c) => (
            <tr key={c.key}>
              <th scope="row">{c.label}</th>
              <td>
                {review.scores[c.key] ?? "-"} / {c.max}
              </td>
            </tr>
          ))}
          <tr>
            <th scope="row">Recommendation</th>
            <td>{review.recommendation ? RECOMMENDATION_LABELS[review.recommendation] : "-"}</td>
          </tr>
        </tbody>
      </table>
      <H>Comments to the author</H>
      <p className="prewrap">{review.commentsToAuthor || <em>None</em>}</p>
      {review.confidentialComments && (
        <>
          <H>Confidential comments to the editor</H>
          <p className="prewrap confidential">{review.confidentialComments}</p>
        </>
      )}
      {review.submittedAt && <p className="hint">Submitted {formatDate(review.submittedAt)}</p>}
    </div>
  );
}
