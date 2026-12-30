import type { Schemas } from "../api/client";
import { RECOMMENDATION_LABELS, formatDate } from "../labels";

/** A submitted review, laid out for reading. Confidential comments appear only when given. */
export function ReviewView({ review, criteria }: { review: Schemas["ReviewDto"]; criteria: Schemas["ReviewCriterion"][] }) {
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
      <h4>Comments to the author</h4>
      <p className="prewrap">{review.commentsToAuthor || <em>None</em>}</p>
      {review.confidentialComments && (
        <>
          <h4>Confidential comments to the editor</h4>
          <p className="prewrap confidential">{review.confidentialComments}</p>
        </>
      )}
      {review.submittedAt && <p className="hint">Submitted {formatDate(review.submittedAt)}</p>}
    </div>
  );
}
