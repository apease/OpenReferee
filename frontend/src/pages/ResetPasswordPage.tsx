import { useState, type FormEvent } from "react";
import { Link } from "react-router";
import { api, errorMessage } from "../api/client";
import { ErrorMessage } from "../components/ErrorMessage";
import { useLinkToken } from "./linkToken";

/** Sets a new password from an emailed reset link. */
export function ResetPasswordPage() {
  const token = useLinkToken();
  const [password, setPassword] = useState("");
  const [result, setResult] = useState<{ approvalRequired: boolean } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const { data, error, response } = await api.POST("/api/auth/password-reset/confirm", {
      body: { token, newPassword: password },
    });
    setBusy(false);
    if (data) setResult(data);
    else setError(errorMessage(error, response));
  }

  if (result) {
    return (
      <section className="narrow">
        <h1>Password changed</h1>
        {result.approvalRequired ? (
          <p>
            Your account is locked after repeated failed sign-in attempts. An administrator has been asked to approve
            your new password; you will get an email when you can sign in.
          </p>
        ) : (
          <p>
            You can now <Link to="/login">sign in</Link> with your new password.
          </p>
        )}
      </section>
    );
  }

  return (
    <section className="narrow">
      <h1>Choose a new password</h1>
      {!token ? (
        <p>
          This link is incomplete. Open the link from your email again, or <Link to="/forgot-password">ask for a new one</Link>.
        </p>
      ) : (
        <form onSubmit={submit}>
          <label>
            New password <span className="hint">(at least 12 characters)</span>
            <input
              type="password"
              autoComplete="new-password"
              required
              minLength={12}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
          </label>
          <ErrorMessage message={error} />
          <button type="submit" disabled={busy}>
            Set password
          </button>
        </form>
      )}
    </section>
  );
}
