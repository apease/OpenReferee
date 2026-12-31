import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Link } from "react-router";
import { api, errorMessage, type Schemas } from "../api/client";
import { OUTCOME_LABELS, endOfDay, formatDate } from "../labels";
import { ErrorMessage } from "./ErrorMessage";

/**
 * Assigns reviewers to many papers at once. The plan is previewed first; applying it opens review
 * rounds where needed and sends the invitations.
 */
export function BulkAssignPanel({ venueId, trackId, onApplied }: { venueId: number; trackId?: number; onApplied: () => void }) {
  const [perPaper, setPerPaper] = useState(3);
  const [emails, setEmails] = useState("");
  const [due, setDue] = useState("");
  const [plan, setPlan] = useState<Schemas["BulkAssignmentDto"] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function run(apply: boolean) {
    setError(null);
    setBusy(true);
    const reviewerEmails = emails
      .split(/[\s,;]+/)
      .map((e) => e.trim())
      .filter(Boolean);
    const { data, error, response } = await api.POST("/api/venues/{venueId}/bulk-assignments", {
      params: { path: { venueId } },
      body: { reviewersPerPaper: perPaper, reviewerEmails, trackId, dueAt: due ? endOfDay(due) : undefined, apply },
    });
    setBusy(false);
    if (!data) {
      setError(errorMessage(error, response));
      return;
    }
    setPlan(data);
    if (apply) onApplied();
  }

  return (
    <details className="review-details">
      <summary>Assign reviewers in bulk</summary>
      <p className="hint">
        Papers with the fewest eligible reviewers are staffed first, and each place goes to the eligible reviewer with the
        fewest open requests. Conflicted reviewers and reviewers already asked are never chosen. Running it again tops
        papers up to the number you set.
      </p>
      <form
        className="inline"
        onSubmit={(e: FormEvent) => {
          e.preventDefault();
          void run(false);
        }}
      >
        <label>
          Reviewers per paper
          <input type="number" min={1} max={10} required value={perPaper} onChange={(e) => setPerPaper(Number(e.target.value))} />
        </label>
        <label>
          Reviewer emails <span className="hint">(blank: everyone with the reviewer role)</span>
          <input value={emails} onChange={(e) => setEmails(e.target.value)} size={40} />
        </label>
        <label>
          Due <span className="hint">(blank: venue default)</span>
          <input type="date" value={due} onChange={(e) => setDue(e.target.value)} />
        </label>
        <button type="submit" className="secondary" disabled={busy}>
          Preview
        </button>
      </form>
      <ErrorMessage message={error} />
      {plan && (
        <>
          <h4>{plan.applied ? "Invitations sent" : "Proposed assignments"}</h4>
          <table>
            <thead>
              <tr>
                <th scope="col">Paper</th>
                <th scope="col">Already</th>
                <th scope="col">{plan.applied ? "Invited" : "To invite"}</th>
                <th scope="col">Unfilled</th>
              </tr>
            </thead>
            <tbody>
              {plan.papers.map((p) => (
                <tr key={p.submissionId}>
                  <td>
                    <Link to={`/submissions/${p.submissionId}`}>{p.title}</Link>
                    {p.trackName && <div className="hint">{p.trackName}</div>}
                  </td>
                  <td>{p.existing}</td>
                  <td>{p.skipped ? <span className="hint">{p.skipped}</span> : p.added.map((r) => r.name).join(", ") || "-"}</td>
                  <td className={p.unfilled > 0 ? "overdue" : undefined}>{p.unfilled || ""}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <h4>Reviewer load (open requests in this venue)</h4>
          <table>
            <tbody>
              {plan.reviewers.map((r) => (
                <tr key={r.userId}>
                  <td>{r.name}</td>
                  <td>
                    {r.before} &rarr; {r.after}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {!plan.applied && plan.papers.some((p) => p.added.length > 0) && (
            <p>
              <button
                type="button"
                disabled={busy}
                onClick={() => {
                  if (confirm("Send these invitations? Papers not yet under review will be sent to review.")) void run(true);
                }}
              >
                Send invitations
              </button>
            </p>
          )}
        </>
      )}
    </details>
  );
}

/** Decisions held for batch release, with a button to release them together. */
export function PendingDecisionsPanel({ venueId, trackId, refreshKey }: { venueId: number; trackId?: number; refreshKey: number }) {
  const [items, setItems] = useState<Schemas["PendingDecisionDto"][] | null>(null);
  const [result, setResult] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    const { data } = await api.GET("/api/venues/{venueId}/decisions/pending", { params: { path: { venueId } } });
    setItems(data ?? []);
  }, [venueId]);

  useEffect(() => {
    void load();
  }, [load, refreshKey]);

  const shown = (items ?? []).filter((d) => trackId == null || d.trackId === trackId);
  if (shown.length === 0 && !result) return null;

  async function release() {
    if (!confirm(`Release ${shown.length} decision(s)? The authors will be told at once. This cannot be undone.`)) return;
    setError(null);
    const { data, error, response } = await api.POST("/api/venues/{venueId}/decisions/release", {
      params: { path: { venueId } },
      body: { decisionIds: shown.map((d) => d.decisionId), trackId },
    });
    if (data) {
      setResult(
        `Released ${data.released} decision(s).` +
          (data.skippedForConflict ? ` ${data.skippedForConflict} skipped because of a conflict of interest.` : ""),
      );
      await load();
    } else setError(errorMessage(error, response));
  }

  return (
    <section>
      <h2>Decisions awaiting release ({shown.length})</h2>
      {shown.length > 0 && (
        <>
      <table>
        <thead>
          <tr>
            <th scope="col">Paper</th>
            <th scope="col">Track</th>
            <th scope="col">Decision</th>
            <th scope="col">Decided</th>
          </tr>
        </thead>
        <tbody>
          {shown.map((d) => (
            <tr key={d.decisionId}>
              <td>
                <Link to={`/submissions/${d.submissionId}`}>{d.title}</Link>
              </td>
              <td>{d.trackName ?? "-"}</td>
              <td>{OUTCOME_LABELS[d.outcome]}</td>
              <td>
                {formatDate(d.decidedAt)}
                <div className="hint">{d.decidedBy}</div>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>
        <button type="button" onClick={() => void release()}>
          Release all {trackId != null ? "in this track" : ""}
        </button>
      </p>
        </>
      )}
      {result && <p role="status">{result}</p>}
      <ErrorMessage message={error} />
    </section>
  );
}
