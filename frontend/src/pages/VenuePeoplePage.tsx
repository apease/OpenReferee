import { useCallback, useEffect, useState, type FormEvent } from "react";
import { useParams } from "react-router";
import { api, errorMessage, type Schemas } from "../api/client";
import { useAuth } from "../auth";
import { VenueHeading } from "../components/VenueImage";
import { ErrorMessage } from "../components/ErrorMessage";
import { ROLE_LABELS } from "../labels";

type Role = Schemas["GrantRoleRequest"]["role"];

/** The people holding roles in one venue. Editors may add reviewers; administrators may add anyone. */
export function VenuePeoplePage() {
  const venueId = Number(useParams().venueId);
  const { me } = useAuth();
  const [venue, setVenue] = useState<Schemas["VenueDto"] | null>(null);
  const [roles, setRoles] = useState<Schemas["RoleAssignmentDto"][]>([]);
  const [form, setForm] = useState<{ email: string; role: Role }>({ email: "", role: "REVIEWER" });
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    const path = { params: { path: { venueId } } };
    const [v, r] = await Promise.all([api.GET("/api/venues/{venueId}", path), api.GET("/api/venues/{venueId}/roles", path)]);
    if (v.data) setVenue(v.data);
    if (r.data) setRoles(r.data);
    else setError(errorMessage(r.error, r.response));
  }, [venueId]);

  useEffect(() => {
    void load();
  }, [load]);

  async function grant(e: FormEvent) {
    e.preventDefault();
    setError(null);
    const { data, error, response } = await api.POST("/api/venues/{venueId}/roles", {
      params: { path: { venueId } },
      body: form,
    });
    if (!data) {
      setError(errorMessage(error, response));
      return;
    }
    setForm({ ...form, email: "" });
    await load();
  }

  async function revoke(assignmentId: number) {
    setError(null);
    const { error, response } = await api.DELETE("/api/venues/{venueId}/roles/{assignmentId}", {
      params: { path: { venueId, assignmentId } },
    });
    if (!response.ok) setError(errorMessage(error, response));
    await load();
  }

  const isAdmin = me?.systemAdmin ?? false;
  const canRevoke = (role: Role) => isAdmin || role === "REVIEWER";

  return (
    <section>
      <VenueHeading venue={venue}>{venue ? venue.name : "Venue"}: people</VenueHeading>
      <table>
        <thead>
          <tr>
            <th scope="col">Name</th>
            <th scope="col">Email</th>
            <th scope="col">Role</th>
            <th scope="col">
                <span className="visually-hidden">Actions</span>
              </th>
          </tr>
        </thead>
        <tbody>
          {roles.map((r) => (
            <tr key={r.id}>
              <td>{r.userDisplayName}</td>
              <td>{r.userEmail}</td>
              <td>{ROLE_LABELS[r.role]}</td>
              <td>
                {canRevoke(r.role) && (
                  <button type="button" className="link" onClick={() => revoke(r.id)}>
                    Remove
                  </button>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>

      <h2>Add a person</h2>
      <form onSubmit={grant} className="inline">
        <label>
          Email of a registered user
          <input type="email" required value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} />
        </label>
        <label>
          Role
          <select value={form.role} onChange={(e) => setForm({ ...form, role: e.target.value as Role })}>
            <option value="REVIEWER">Reviewer</option>
            {isAdmin && <option value="EDITOR">Editor</option>}
            {isAdmin && <option value="SUBMITTER">{ROLE_LABELS.SUBMITTER}</option>}
          </select>
        </label>
        <button type="submit">Add</button>
      </form>
      <ErrorMessage message={error} />
    </section>
  );
}
