import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Link } from "react-router";
import { api, errorMessage, type Schemas } from "../../api/client";
import { ErrorMessage } from "../../components/ErrorMessage";
import { VenueName } from "../../components/VenueImage";

type Kind = Schemas["CreateVenueRequest"]["kind"];

export function VenuesPage() {
  const [venues, setVenues] = useState<Schemas["VenueDto"][]>([]);
  const [form, setForm] = useState<{ slug: string; name: string; kind: Kind }>({ slug: "", name: "", kind: "JOURNAL" });
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    const { data, error, response } = await api.GET("/api/venues");
    if (data) setVenues(data);
    else setError(errorMessage(error, response));
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  async function create(e: FormEvent) {
    e.preventDefault();
    setError(null);
    const { data, error, response } = await api.POST("/api/venues", { body: form });
    if (!data) {
      setError(errorMessage(error, response));
      return;
    }
    setForm({ slug: "", name: "", kind: "JOURNAL" });
    await load();
  }

  return (
    <section>
      <h1>Venues</h1>
      <table>
        <thead>
          <tr>
            <th scope="col">Name</th>
            <th scope="col">Short code</th>
            <th scope="col">Type</th>
            <th scope="col">Submissions</th>
            <th scope="col">
                <span className="visually-hidden">Actions</span>
              </th>
          </tr>
        </thead>
        <tbody>
          {venues.map((v) => (
            <tr key={v.id}>
              <td>
                <VenueName id={v.id} name={v.name} hasImage={v.hasImage} />
              </td>
              <td>
                <code>{v.slug}</code>
              </td>
              <td>{v.kind === "JOURNAL" ? "Journal" : "Conference"}</td>
              <td>{v.submissionsOpen ? "Open" : "Closed"}</td>
              <td>
                <Link to={`/venues/${v.id}/submissions`}>Submissions</Link> &middot;{" "}
                <Link to={`/venues/${v.id}/settings`}>Settings</Link> &middot;{" "}
                <Link to={`/venues/${v.id}/people`}>People</Link>
              </td>
            </tr>
          ))}
        </tbody>
      </table>

      <h2>Add a venue</h2>
      <form onSubmit={create} className="inline">
        <label>
          Name
          <input required value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} />
        </label>
        <label>
          Short code
          <input
            required
            pattern={"[a-z0-9][a-z0-9\\-]{1,63}"}
            title="2-64 lower-case letters, digits or hyphens, starting with a letter or digit"
            value={form.slug}
            onChange={(e) => setForm({ ...form, slug: e.target.value })}
          />
        </label>
        <label>
          Type
          <select value={form.kind} onChange={(e) => setForm({ ...form, kind: e.target.value as Kind })}>
            <option value="JOURNAL">Journal</option>
            <option value="CONFERENCE">Conference</option>
          </select>
        </label>
        <button type="submit">Add venue</button>
      </form>
      <p className="hint">
        The short code is a brief unique name for the venue, such as jtr or icse-2027: lower-case letters, digits and
        hyphens. It cannot be changed later.
      </p>
      <ErrorMessage message={error} />
    </section>
  );
}
