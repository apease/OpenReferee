import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router";
import { api, errorMessage, type Schemas } from "../../api/client";
import { ErrorMessage } from "../../components/ErrorMessage";
import { formatDate, kindLabel } from "../../labels";

/** System-wide figures and the health of the outgoing mail queue. */
export function ReportsPage() {
  const [report, setReport] = useState<Schemas["SystemReportDto"] | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    const { data, error, response } = await api.GET("/api/admin/report");
    if (data) setReport(data);
    else setError(errorMessage(error, response));
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  async function retry(id: number) {
    const { error, response } = await api.POST("/api/admin/mail/{notificationId}/retry", {
      params: { path: { notificationId: id } },
    });
    if (!response.ok) setError(errorMessage(error, response));
    await load();
  }

  if (!report) return error ? <ErrorMessage message={error} /> : <p>Loading...</p>;
  const m = report.mail;
  return (
    <section>
      <h1>Reports</h1>
      <ul className="stats">
        <li>
          <strong>{report.users}</strong> users ({report.enabledUsers} active)
        </li>
        <li>
          <strong>{m.pending}</strong> emails waiting to send
        </li>
        <li className={m.failed > 0 ? "alert-stat" : undefined}>
          <strong>{m.failed}</strong> emails failed
        </li>
        <li>
          <strong>{m.sentLast24Hours}</strong> emails sent in the last 24 hours
        </li>
      </ul>

      <h2>Venues</h2>
      <table>
        <caption className="visually-hidden">Venues and their current workload</caption>
        <thead>
          <tr>
            <th scope="col">Venue</th>
            <th scope="col">Type</th>
            <th scope="col">Submissions</th>
            <th scope="col">Under review</th>
            <th scope="col">Decisions awaiting release</th>
          </tr>
        </thead>
        <tbody>
          {report.venues.map((v) => (
            <tr key={v.id}>
              <td>
                <Link to={`/venues/${v.id}/report`}>{v.name}</Link>
              </td>
              <td>{kindLabel(v.kind)}</td>
              <td>{v.submissions}</td>
              <td>{v.underReview}</td>
              <td>{v.awaitingRelease}</td>
            </tr>
          ))}
        </tbody>
      </table>

      <h2>Failed emails</h2>
      <ErrorMessage message={error} />
      {m.failedItems.length === 0 ? (
        <p>None.</p>
      ) : (
        <table>
          <caption className="visually-hidden">Emails that could not be delivered after every retry</caption>
          <thead>
            <tr>
              <th scope="col">To</th>
              <th scope="col">Subject</th>
              <th scope="col">Last error</th>
              <th scope="col">Gave up</th>
              <th scope="col">
                <span className="visually-hidden">Actions</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {m.failedItems.map((f) => (
              <tr key={f.id}>
                <td>{f.toEmail}</td>
                <td>{f.subject}</td>
                <td>
                  <code>{f.lastError}</code>
                </td>
                <td>
                  {formatDate(f.failedAt)} after {f.attempts} attempts
                </td>
                <td>
                  <button type="button" className="link" onClick={() => void retry(f.id)}>
                    Retry
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}
