import { useCallback, useEffect, useState, type FormEvent } from "react";
import { api, errorMessage, type Schemas } from "../api/client";
import { ErrorMessage } from "./ErrorMessage";

const SOURCE_LABELS: Record<Schemas["ConflictDto"]["source"], string> = {
  AUTHOR: "Named by the author",
  REVIEWER: "Declared by a reviewer",
  EDITOR: "Recorded by an editor",
};

/** Conflicts of interest on a submission. Authors see and manage only the ones they named. */
export function ConflictsPanel({ submissionId, asOwner }: { submissionId: number; asOwner: boolean }) {
  const [items, setItems] = useState<Schemas["ConflictDto"][]>([]);
  const [email, setEmail] = useState("");
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const path = { params: { path: { submissionId } } };

  const load = useCallback(async () => {
    const { data } = await api.GET("/api/submissions/{submissionId}/conflicts", { params: { path: { submissionId } } });
    if (data) setItems(data);
  }, [submissionId]);

  useEffect(() => {
    void load();
  }, [load]);

  async function add(e: FormEvent) {
    e.preventDefault();
    setError(null);
    const { data, error, response } = await api.POST("/api/submissions/{submissionId}/conflicts", {
      ...path,
      body: { email, reason },
    });
    if (!data) {
      setError(errorMessage(error, response));
      return;
    }
    setEmail("");
    setReason("");
    await load();
  }

  async function remove(conflictId: number) {
    await api.DELETE("/api/submissions/{submissionId}/conflicts/{conflictId}", {
      params: { path: { submissionId, conflictId } },
    });
    await load();
  }

  return (
    <>
      <h2>Conflicts of interest</h2>
      <p className="hint">
        {asOwner
          ? "People who should not review or handle this paper, such as close collaborators or competitors."
          : "People who must not review or handle this paper, besides its authors."}
      </p>
      {items.length > 0 && (
        <table>
          <tbody>
            {items.map((c) => (
              <tr key={c.id}>
                <td>{c.email}</td>
                <td>{c.reason}</td>
                {!asOwner && <td>{SOURCE_LABELS[c.source]}</td>}
                <td>
                  <button type="button" className="link" onClick={() => remove(c.id)}>
                    Remove
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      <form onSubmit={add} className="inline">
        <label>
          Email
          <input type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        </label>
        <label>
          Reason
          <input value={reason} onChange={(e) => setReason(e.target.value)} />
        </label>
        <button type="submit" className="secondary">
          Add conflict
        </button>
      </form>
      <ErrorMessage message={error} />
    </>
  );
}
