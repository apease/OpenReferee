import { useEffect, useState } from "react";
import { Link, useParams } from "react-router";
import { api, apiUrl, errorMessage, type Schemas } from "../api/client";
import { ErrorMessage } from "../components/ErrorMessage";
import { OUTCOME_LABELS, STATUS_LABELS } from "../labels";

const percent = (x: number | null) => (x == null ? "-" : `${Math.round(x * 100)}%`);
const days = (x: number | null) => (x == null ? "-" : `${x.toFixed(1)} days`);

/** A venue's figures for its editors, with a CSV export of its submissions. */
export function VenueReportPage() {
  const venueId = Number(useParams().venueId);
  const [r, setR] = useState<Schemas["VenueReportDto"] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    void api.GET("/api/venues/{venueId}/report", { params: { path: { venueId } } }).then(({ data, error, response }) => {
      if (data) setR(data);
      else setError(errorMessage(error, response));
    });
  }, [venueId]);

  if (!r) return error ? <ErrorMessage message={error} /> : <p>Loading...</p>;
  const statuses = Object.entries(r.submissionsByStatus) as [keyof typeof STATUS_LABELS, number][];
  const outcomes = Object.entries(r.releasedDecisions) as [keyof typeof OUTCOME_LABELS, number][];
  return (
    <section>
      <h1>{r.venueName}: report</h1>
      <p>
        <Link to={`/venues/${venueId}/submissions`}>Submissions</Link> &middot;{" "}
        <a href={apiUrl(`/api/venues/${venueId}/submissions/export`)}>Download submissions (CSV)</a>
      </p>
      <ul className="stats">
        <li>
          <strong>{percent(r.acceptanceRate)}</strong> acceptance rate
        </li>
        <li>
          <strong>{days(r.medianDaysToFirstDecision)}</strong> median time to first decision
        </li>
        <li>
          <strong>{days(r.medianDaysToReview)}</strong> median time to review
        </li>
        <li className={r.overdueReviews > 0 ? "alert-stat" : undefined}>
          <strong>{r.overdueReviews}</strong> overdue reviews
        </li>
        <li>
          <strong>{r.decisionsAwaitingRelease}</strong> decisions awaiting release
        </li>
      </ul>

      <div className="report-grid">
        <div>
          <h2>Submissions by status</h2>
          <table>
            <tbody>
              {statuses.length === 0 && (
                <tr>
                  <td>No submissions yet.</td>
                </tr>
              )}
              {statuses.map(([k, n]) => (
                <tr key={k}>
                  <th scope="row">{STATUS_LABELS[k]}</th>
                  <td>{n}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        {r.submissionsByTrack.length > 1 && (
          <div>
            <h2>Submissions by track</h2>
            <table>
              <tbody>
                {r.submissionsByTrack.map((t) => (
                  <tr key={t.name}>
                    <th scope="row">{t.name}</th>
                    <td>{t.count}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <div>
          <h2>Released decisions</h2>
          <table>
            <tbody>
              {outcomes.length === 0 && (
                <tr>
                  <td>None yet.</td>
                </tr>
              )}
              {outcomes.map(([k, n]) => (
                <tr key={k}>
                  <th scope="row">{OUTCOME_LABELS[k]}</th>
                  <td>{n}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div>
          <h2>Review invitations</h2>
          <table>
            <tbody>
              <tr>
                <th scope="row">Sent</th>
                <td>{r.invitations}</td>
              </tr>
              <tr>
                <th scope="row">Accepted</th>
                <td>{r.invitationsAccepted}</td>
              </tr>
              <tr>
                <th scope="row">Declined</th>
                <td>{r.invitationsDeclined}</td>
              </tr>
              <tr>
                <th scope="row">Reviews submitted</th>
                <td>{r.reviewsSubmitted}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>

      <h2>Reviewer load</h2>
      {r.reviewerLoad.length === 0 ? (
        <p>No reviewers invited yet.</p>
      ) : (
        <table>
          <thead>
            <tr>
              <th scope="col">Reviewer</th>
              <th scope="col">Open requests</th>
              <th scope="col">Reviews completed</th>
            </tr>
          </thead>
          <tbody>
            {r.reviewerLoad.map((l) => (
              <tr key={l.email}>
                <td>
                  {l.name}
                  <div className="hint">{l.email}</div>
                </td>
                <td>{l.open}</td>
                <td>{l.completed}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}
