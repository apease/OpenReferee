import { useState, type FormEvent } from "react";
import { api, errorMessage } from "../api/client";
import { useAuth } from "../auth";
import { ErrorMessage } from "../components/ErrorMessage";

export function AccountPage() {
  const { me } = useAuth();
  const [currentPassword, setCurrent] = useState("");
  const [newPassword, setNew] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setDone(false);
    const { error, response } = await api.POST("/api/auth/password", { body: { currentPassword, newPassword } });
    if (response.ok) {
      setDone(true);
      setCurrent("");
      setNew("");
    } else {
      setError(errorMessage(error, response));
    }
  }

  return (
    <section className="narrow">
      <h1>Account</h1>
      <p>
        {me?.displayName} &lt;{me?.email}&gt;
      </p>
      <h2>Change password</h2>
      <form onSubmit={submit}>
        <label>
          Current password
          <input type="password" autoComplete="current-password" required value={currentPassword} onChange={(e) => setCurrent(e.target.value)} />
        </label>
        <label>
          New password <span className="hint">(at least 12 characters)</span>
          <input type="password" autoComplete="new-password" required minLength={12} value={newPassword} onChange={(e) => setNew(e.target.value)} />
        </label>
        <ErrorMessage message={error} />
        {done && <p role="status">Password changed.</p>}
        <button type="submit">Change password</button>
      </form>
    </section>
  );
}
