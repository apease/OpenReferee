import { useEffect, useState } from "react";
import { Link } from "react-router";
import { api, type Schemas } from "../api/client";
import { formatDate } from "../labels";

export function NotificationsPage({ onChange }: { onChange: () => void }) {
  const [inbox, setInbox] = useState<Schemas["InboxDto"] | null>(null);

  async function load() {
    const { data } = await api.GET("/api/notifications", { params: { query: { size: 100 } } });
    if (data) setInbox(data);
    onChange();
  }

  useEffect(() => {
    void load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function markRead(id: number) {
    await api.POST("/api/notifications/{notificationId}/read", { params: { path: { notificationId: id } } });
    await load();
  }

  if (!inbox) return <p>Loading...</p>;
  return (
    <section className="medium">
      <h1>Notifications</h1>
      {inbox.unread > 0 && (
        <p>
          <button
            type="button"
            className="secondary"
            onClick={async () => {
              await api.POST("/api/notifications/read-all");
              await load();
            }}
          >
            Mark all as read
          </button>
        </p>
      )}
      {inbox.items.length === 0 && <p>No notifications yet.</p>}
      <ul className="inbox">
        {inbox.items.map((n) => (
          <li key={n.id} className={n.readAt ? undefined : "unread"}>
            <div className="inbox-head">
              <strong>{n.subject}</strong>
              <span className="hint">{formatDate(n.createdAt)}</span>
            </div>
            <p className="prewrap">{n.body}</p>
            <p>
              {n.link && (
                <Link to={n.link} onClick={() => !n.readAt && void markRead(n.id)}>
                  Open
                </Link>
              )}{" "}
              {!n.readAt && (
                <button type="button" className="link" onClick={() => void markRead(n.id)}>
                  Mark as read
                </button>
              )}
            </p>
          </li>
        ))}
      </ul>
    </section>
  );
}
