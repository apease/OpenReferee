import { useState, type FormEvent } from "react";
import { Link, useLocation, useNavigate } from "react-router";
import { api, errorMessage } from "../api/client";
import { useAuth } from "../auth";
import { ErrorMessage } from "../components/ErrorMessage";

export function LoginPage() {
  const { setMe } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const { data, error, response } = await api.POST("/api/auth/login", { body: { email, password } });
    setBusy(false);
    if (!data) {
      setError(errorMessage(error, response));
      return;
    }
    setMe(data);
    const from = (location.state as { from?: string } | null)?.from;
    navigate(from ?? "/", { replace: true });
  }

  return (
    <section className="narrow">
      <h1>Sign in</h1>
      <form onSubmit={submit}>
        <label>
          Email
          <input type="email" autoComplete="username" required value={email} onChange={(e) => setEmail(e.target.value)} />
        </label>
        <label>
          Password
          <input
            type="password"
            autoComplete="current-password"
            required
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
        </label>
        <ErrorMessage message={error} />
        <button type="submit" disabled={busy}>
          Sign in
        </button>
      </form>
      <p className="hint">
        An account is locked after three failed attempts in a row. To reopen it, reset your password; an administrator
        then approves the new one.
      </p>
      <p>
        <Link to="/forgot-password">Forgot your password?</Link> &middot; No account yet? <Link to="/register">Register</Link>
      </p>
    </section>
  );
}
