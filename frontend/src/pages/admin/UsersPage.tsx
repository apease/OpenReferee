import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Link } from "react-router";
import { api, errorMessage, type Schemas } from "../../api/client";
import { useAuth } from "../../auth";
import { ErrorMessage } from "../../components/ErrorMessage";
import { ROLE_LABELS, formatDate } from "../../labels";

/** A user's venue roles, one line per venue, each linking to that venue's people page. */
function VenueRoles({ roles }: { roles: Schemas["UserVenueRoleDto"][] }) {
  if (roles.length === 0) return <span className="hint">None</span>;
  const byVenue = new Map<number, { name: string; roles: string[] }>();
  for (const r of roles) {
    const v = byVenue.get(r.venueId) ?? { name: r.venueName, roles: [] };
    v.roles.push(ROLE_LABELS[r.role]);
    byVenue.set(r.venueId, v);
  }
  return (
    <ul className="venue-roles">
      {[...byVenue].map(([id, v]) => (
        <li key={id}>
          <Link to={`/venues/${id}/people`}>{v.name}</Link>: {v.roles.join(", ")}
        </li>
      ))}
    </ul>
  );
}

export function UsersPage() {
  const { me } = useAuth();
  const [q, setQ] = useState("");
  const [page, setPage] = useState<Schemas["PageResponseUserDto"] | null>(null);
  const [form, setForm] = useState({ email: "", displayName: "", password: "", systemAdmin: false });
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async (query: string, pageNo = 0) => {
    const { data, error, response } = await api.GET("/api/admin/users", {
      params: { query: { q: query, page: pageNo, size: 50 } },
    });
    if (data) setPage(data);
    else setError(errorMessage(error, response));
  }, []);

  useEffect(() => {
    void load("");
  }, [load]);

  async function update(userId: number, body: Schemas["UpdateUserRequest"]) {
    setError(null);
    const { error, response } = await api.PATCH("/api/admin/users/{userId}", { params: { path: { userId } }, body });
    if (!response.ok) setError(errorMessage(error, response));
    await load(q, page?.page ?? 0);
  }

  async function unlock(userId: number) {
    setError(null);
    const { error, response } = await api.POST("/api/admin/users/{userId}/unlock", { params: { path: { userId } } });
    if (!response.ok) setError(errorMessage(error, response));
    await load(q, page?.page ?? 0);
  }

  async function create(e: FormEvent) {
    e.preventDefault();
    setError(null);
    const { data, error, response } = await api.POST("/api/admin/users", { body: form });
    if (!data) {
      setError(errorMessage(error, response));
      return;
    }
    setForm({ email: "", displayName: "", password: "", systemAdmin: false });
    await load(q);
  }

  return (
    <section>
      <h1>Users</h1>
      <form
        className="inline"
        role="search"
        onSubmit={(e) => {
          e.preventDefault();
          void load(q);
        }}
      >
        <label>
          Search by name or email
          <input value={q} onChange={(e) => setQ(e.target.value)} />
        </label>
        <button type="submit">Search</button>
      </form>
      <ErrorMessage message={error} />
      <table>
        <thead>
          <tr>
            <th scope="col">Name</th>
            <th scope="col">Email</th>
            <th scope="col">Venue roles</th>
            <th scope="col">Administrator</th>
            <th scope="col">Status</th>
          </tr>
        </thead>
        <tbody>
          {page?.items.map((u) => {
            const self = u.id === me?.id;
            return (
              <tr key={u.id}>
                <td>{u.displayName}</td>
                <td>{u.email}</td>
                <td>
                  <VenueRoles roles={u.venueRoles} />
                </td>
                <td>
                  <input
                    type="checkbox"
                    aria-label={`Administrator: ${u.email}`}
                    checked={u.systemAdmin}
                    disabled={self}
                    onChange={(e) => update(u.id, { systemAdmin: e.target.checked })}
                  />
                </td>
                <td>
                  {u.enabled ? "Active" : "Disabled"}{" "}
                  {!self && (
                    <button type="button" className="link" onClick={() => update(u.id, { enabled: !u.enabled })}>
                      {u.enabled ? "Disable" : "Enable"}
                    </button>
                  )}
                  {u.lockedAt && (
                    <p>
                      Locked after failed sign-ins, {formatDate(u.lockedAt)}.{" "}
                      {u.unlockRequestedAt ? (
                        <>
                          New password set {formatDate(u.unlockRequestedAt)}.{" "}
                          <button type="button" onClick={() => unlock(u.id)}>
                            Approve and unlock
                          </button>
                        </>
                      ) : (
                        <span className="hint">Waiting for the owner to reset the password.</span>
                      )}
                    </p>
                  )}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
      {page && page.total > page.size && (
        <p className="pager">
          <button type="button" disabled={page.page === 0} onClick={() => load(q, page.page - 1)}>
            Previous
          </button>{" "}
          Page {page.page + 1} of {Math.ceil(page.total / page.size)}{" "}
          <button type="button" disabled={(page.page + 1) * page.size >= page.total} onClick={() => load(q, page.page + 1)}>
            Next
          </button>
        </p>
      )}

      <h2>Add a user</h2>
      <form onSubmit={create} className="inline">
        <label>
          Name
          <input required value={form.displayName} onChange={(e) => setForm({ ...form, displayName: e.target.value })} />
        </label>
        <label>
          Email
          <input type="email" required value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} />
        </label>
        <label>
          Initial password
          <input type="password" autoComplete="new-password" required minLength={12} value={form.password} onChange={(e) => setForm({ ...form, password: e.target.value })} />
        </label>
        <label className="check">
          <input type="checkbox" checked={form.systemAdmin} onChange={(e) => setForm({ ...form, systemAdmin: e.target.checked })} />
          Administrator
        </label>
        <button type="submit">Add user</button>
      </form>
    </section>
  );
}
