import { useCallback, useEffect, useState } from "react";
import { api, errorMessage, type Schemas } from "../api/client";
import { fromLocalInput, toLocalInput } from "../labels";
import { ErrorMessage } from "./ErrorMessage";

type Row = { id?: number; name: string; description: string; deadline: string };

/** Adds, edits and removes a conference's tracks and their submission deadlines. */
export function TracksEditor({ venueId }: { venueId: number }) {
  const [rows, setRows] = useState<Row[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState<string | null>(null);

  const load = useCallback(async () => {
    const { data } = await api.GET("/api/venues/{venueId}/tracks", { params: { path: { venueId } } });
    setRows(
      (data ?? []).map((t: Schemas["TrackDto"]) => ({
        id: t.id,
        name: t.name,
        description: t.description,
        deadline: toLocalInput(t.submissionDeadline),
      })),
    );
  }, [venueId]);

  useEffect(() => {
    void load();
  }, [load]);

  const set = (i: number, change: Partial<Row>) => setRows(rows.map((r, j) => (i === j ? { ...r, ...change } : r)));

  async function save(r: Row) {
    setError(null);
    setSaved(null);
    const body = { name: r.name, description: r.description, submissionDeadline: fromLocalInput(r.deadline) };
    const res = r.id
      ? await api.PUT("/api/tracks/{trackId}", { params: { path: { trackId: r.id } }, body })
      : await api.POST("/api/venues/{venueId}/tracks", { params: { path: { venueId } }, body });
    if (res.data) {
      setSaved(`Saved the ${res.data.name} track.`);
      await load();
    } else setError(errorMessage(res.error, res.response));
  }

  async function remove(r: Row, i: number) {
    setError(null);
    if (!r.id) {
      setRows(rows.filter((_, j) => j !== i));
      return;
    }
    const { error, response } = await api.DELETE("/api/tracks/{trackId}", { params: { path: { trackId: r.id } } });
    if (response.ok) await load();
    else setError(errorMessage(error, response));
  }

  return (
    <section>
      <h2>Tracks</h2>
      <p className="hint">
        When a conference has tracks, authors must choose one. A track with a deadline refuses new submissions once it has
        passed; deadlines are in your local time.
      </p>
      {rows.map((r, i) => (
        <div className="author-row" key={r.id ?? `new-${i}`}>
          <label>
            Name
            <input required value={r.name} onChange={(e) => set(i, { name: e.target.value })} />
          </label>
          <label>
            Description
            <input value={r.description} onChange={(e) => set(i, { description: e.target.value })} />
          </label>
          <label>
            Submission deadline
            <input type="datetime-local" value={r.deadline} onChange={(e) => set(i, { deadline: e.target.value })} />
          </label>
          <span className="row-actions">
            <button type="button" className="link" disabled={!r.name.trim()} onClick={() => void save(r)}>
              Save
            </button>
            <button type="button" className="link" onClick={() => void remove(r, i)}>
              Remove
            </button>
          </span>
        </div>
      ))}
      <p>
        <button type="button" className="secondary" onClick={() => setRows([...rows, { name: "", description: "", deadline: "" }])}>
          Add track
        </button>
      </p>
      {saved && <p role="status">{saved}</p>}
      <ErrorMessage message={error} />
    </section>
  );
}
