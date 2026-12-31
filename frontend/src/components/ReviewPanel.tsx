import { useCallback, useEffect, useState, type FormEvent } from "react";
import { api, errorMessage, type Schemas } from "../api/client";
import { ASSIGNMENT_LABELS, RECOMMENDATION_LABELS, endOfDay, formatDay, toDateInput } from "../labels";
import { ErrorMessage } from "./ErrorMessage";
import { ReviewView } from "./ReviewView";

type Rounds = Schemas["RoundsDto"];
type Assignment = Schemas["EditorAssignmentDto"];

/** The handling editor's view of a paper's review: rounds, invitations, deadlines and reviews. */
export function ReviewPanel({
  submissionId,
  status,
  onChange,
}: {
  submissionId: number;
  status: Schemas["SubmissionDto"]["status"];
  onChange: () => void;
}) {
  const [data, setData] = useState<Rounds | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    const { data, error, response } = await api.GET("/api/submissions/{submissionId}/rounds", {
      params: { path: { submissionId } },
    });
    if (data) setData(data);
    else setError(errorMessage(error, response));
  }, [submissionId]);

  useEffect(() => {
    void load();
  }, [load]);

  async function startRound() {
    setError(null);
    const res = await api.POST("/api/submissions/{submissionId}/rounds", { params: { path: { submissionId } } });
    if (res.data) {
      setData(res.data);
      onChange();
    } else setError(errorMessage(res.error, res.response));
  }

  async function closeRound() {
    if (!confirm("Close this review round? Invitations still outstanding will be cancelled.")) return;
    setError(null);
    const res = await api.POST("/api/submissions/{submissionId}/rounds/close", { params: { path: { submissionId } } });
    if (res.data) {
      setData(res.data);
      onChange();
    } else setError(errorMessage(res.error, res.response));
  }

  async function assignmentAction(call: Promise<{ data?: Assignment; error?: unknown; response: Response }>) {
    setError(null);
    const { data, error, response } = await call;
    if (!data) setError(errorMessage(error, response));
    await load();
  }

  if (!data) return <ErrorMessage message={error} />;

  return (
    <>
      <h2>Review</h2>
      <ErrorMessage message={error} />
      {data.canStartRound && (
        <p>
          <button type="button" onClick={() => void startRound()}>
            Send to review
          </button>
        </p>
      )}
      {data.rounds.length === 0 && !data.canStartRound && <p>Not yet sent to review.</p>}
      {data.rounds
        .slice()
        .reverse()
        .map((round) => (
          <div key={round.id} className="round">
            <h3>
              Round {round.roundNo} (version {round.versionNo}){round.closedAt ? ", closed" : ""}
            </h3>
            {round.assignments.length === 0 ? (
              <p>No reviewers invited yet.</p>
            ) : (
              <table>
                <thead>
                  <tr>
                    <th scope="col">Reviewer</th>
                    <th scope="col">Status</th>
                    <th scope="col">Due</th>
                    <th scope="col">Recommendation</th>
                    <th scope="col">
                <span className="visually-hidden">Actions</span>
              </th>
                  </tr>
                </thead>
                <tbody>
                  {round.assignments.map((a) => (
                    <AssignmentRow
                      key={a.id}
                      a={a}
                      open={!round.closedAt}
                      onCancel={() => assignmentAction(api.POST("/api/assignments/{assignmentId}/cancel", { params: { path: { assignmentId: a.id } } }))}
                      onDeadline={(dueAt) =>
                        assignmentAction(
                          api.PATCH("/api/assignments/{assignmentId}/deadline", {
                            params: { path: { assignmentId: a.id } },
                            body: { dueAt },
                          }),
                        )
                      }
                    />
                  ))}
                </tbody>
              </table>
            )}
            {round.assignments
              .filter((a) => a.review)
              .map((a) => (
                <details key={a.id} className="review-details">
                  <summary>Review by {a.reviewerName}</summary>
                  <ReviewView review={a.review!} criteria={round.criteria} />
                </details>
              ))}
            {!round.closedAt && <InviteForm roundId={round.id} defaultDays={data.defaultReviewDays} onInvited={load} />}
            {!round.closedAt && status === "UNDER_REVIEW" && (
              <p>
                <button type="button" className="secondary" onClick={() => void closeRound()}>
                  Close review and move to decision
                </button>
              </p>
            )}
          </div>
        ))}
    </>
  );
}

function AssignmentRow({
  a,
  open,
  onCancel,
  onDeadline,
}: {
  a: Assignment;
  open: boolean;
  onCancel: () => void;
  onDeadline: (dueAt: string) => void;
}) {
  const [editing, setEditing] = useState(false);
  const [date, setDate] = useState(toDateInput(a.dueAt));
  const active = open && (a.status === "INVITED" || a.status === "ACCEPTED");

  return (
    <tr>
      <td>
        {a.reviewerName}
        <br />
        <span className="hint">{a.reviewerEmail}</span>
      </td>
      <td>
        {ASSIGNMENT_LABELS[a.status]}
        {a.declineReason && <div className="hint">"{a.declineReason}"</div>}
      </td>
      <td className={a.overdue ? "overdue" : undefined}>
        {editing ? (
          <form
            className="inline compact"
            onSubmit={(e) => {
              e.preventDefault();
              onDeadline(endOfDay(date));
              setEditing(false);
            }}
          >
            <input type="date" aria-label="New deadline" required value={date} onChange={(e) => setDate(e.target.value)} />
            <button type="submit">Set</button>
          </form>
        ) : (
          <>
            {formatDay(a.dueAt)}
            {a.overdue && " (overdue)"}
          </>
        )}
      </td>
      <td>{a.review?.recommendation ? RECOMMENDATION_LABELS[a.review.recommendation] : "-"}</td>
      <td>
        {active && !editing && (
          <>
            <button type="button" className="link" onClick={() => setEditing(true)}>
              Change deadline
            </button>{" "}
            <button type="button" className="link" onClick={onCancel}>
              Cancel
            </button>
          </>
        )}
      </td>
    </tr>
  );
}

function InviteForm({ roundId, defaultDays, onInvited }: { roundId: number; defaultDays: number; onInvited: () => void }) {
  const [email, setEmail] = useState("");
  const [date, setDate] = useState("");
  const [error, setError] = useState<string | null>(null);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    const { data, error, response } = await api.POST("/api/rounds/{roundId}/assignments", {
      params: { path: { roundId } },
      body: { email, dueAt: date ? endOfDay(date) : undefined },
    });
    if (!data) {
      setError(errorMessage(error, response));
      return;
    }
    setEmail("");
    setDate("");
    onInvited();
  }

  return (
    <>
      <h4>Invite a reviewer</h4>
      <form onSubmit={submit} className="inline">
        <label>
          Email of a registered user
          <input type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        </label>
        <label>
          Due <span className="hint">(default: {defaultDays} days)</span>
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        </label>
        <button type="submit">Invite</button>
      </form>
      <ErrorMessage message={error} />
    </>
  );
}
