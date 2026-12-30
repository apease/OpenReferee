import { useCallback, useEffect, useState } from "react";
import { api, errorMessage, type Schemas } from "../../api/client";
import { ErrorMessage } from "../../components/ErrorMessage";

type Action = Schemas["AuditEventDto"]["action"];

const ACTIONS: Action[] = [
  "LOGIN",
  "LOGIN_FAILED",
  "LOGOUT",
  "BOOTSTRAP_ADMIN",
  "USER_REGISTERED",
  "USER_CREATED",
  "USER_UPDATED",
  "PASSWORD_CHANGED",
  "VENUE_CREATED",
  "VENUE_UPDATED",
  "ROLE_GRANTED",
  "ROLE_REVOKED",
  "ADMIN_OVERRIDE",
];

export function AuditPage() {
  const [action, setAction] = useState<Action | "">("");
  const [overridesOnly, setOverridesOnly] = useState(false);
  const [page, setPage] = useState<Schemas["PageResponseAuditEventDto"] | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(
    async (pageNo: number) => {
      const { data, error, response } = await api.GET("/api/admin/audit", {
        params: {
          query: {
            action: action || undefined,
            adminOverride: overridesOnly ? true : undefined,
            page: pageNo,
            size: 50,
          },
        },
      });
      if (data) setPage(data);
      else setError(errorMessage(error, response));
    },
    [action, overridesOnly],
  );

  useEffect(() => {
    void load(0);
  }, [load]);

  return (
    <section>
      <h1>Audit log</h1>
      <div className="inline">
        <label>
          Action
          <select value={action} onChange={(e) => setAction(e.target.value as Action | "")}>
            <option value="">All</option>
            {ACTIONS.map((a) => (
              <option key={a} value={a}>
                {a}
              </option>
            ))}
          </select>
        </label>
        <label className="check">
          <input type="checkbox" checked={overridesOnly} onChange={(e) => setOverridesOnly(e.target.checked)} />
          Administrator overrides only
        </label>
      </div>
      <ErrorMessage message={error} />
      <table>
        <thead>
          <tr>
            <th scope="col">When</th>
            <th scope="col">Who</th>
            <th scope="col">Action</th>
            <th scope="col">Venue</th>
            <th scope="col">Target</th>
            <th scope="col">Details</th>
          </tr>
        </thead>
        <tbody>
          {page?.items.map((e) => (
            <tr key={e.id} className={e.adminOverride ? "override" : undefined}>
              <td>{new Date(e.occurredAt).toLocaleString()}</td>
              <td>{e.actorEmail ?? "-"}</td>
              <td>{e.action}</td>
              <td>{e.venueId ?? "-"}</td>
              <td>{e.targetType ? `${e.targetType} ${e.targetId ?? ""}` : "-"}</td>
              <td>
                <code>{Object.keys(e.details).length ? JSON.stringify(e.details) : ""}</code>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {page && (
        <p className="pager">
          <button type="button" disabled={page.page === 0} onClick={() => load(page.page - 1)}>
            Newer
          </button>{" "}
          {page.total} events{" "}
          <button type="button" disabled={(page.page + 1) * page.size >= page.total} onClick={() => load(page.page + 1)}>
            Older
          </button>
        </p>
      )}
    </section>
  );
}
