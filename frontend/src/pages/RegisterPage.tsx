import { useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router";
import { api, errorMessage } from "../api/client";
import { useAuth } from "../auth";
import { ErrorMessage } from "../components/ErrorMessage";

export function RegisterPage() {
  const { setMe } = useAuth();
  const navigate = useNavigate();
  const [form, setForm] = useState({ email: "", displayName: "", password: "" });
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const created = await api.POST("/api/auth/register", { body: form });
    if (!created.data) {
      setBusy(false);
      setError(errorMessage(created.error, created.response));
      return;
    }
    const login = await api.POST("/api/auth/login", { body: { email: form.email, password: form.password } });
    setBusy(false);
    if (login.data) {
      setMe(login.data);
      navigate("/", { replace: true });
    } else {
      navigate("/login");
    }
  }

  return (
    <section className="narrow">
      <h1>Register</h1>
      <form onSubmit={submit}>
        <label>
          Name
          <input required value={form.displayName} onChange={(e) => setForm({ ...form, displayName: e.target.value })} />
        </label>
        <label>
          Email
          <input
            type="email"
            autoComplete="username"
            required
            value={form.email}
            onChange={(e) => setForm({ ...form, email: e.target.value })}
          />
        </label>
        <label>
          Password <span className="hint">(at least 12 characters)</span>
          <input
            type="password"
            autoComplete="new-password"
            required
            minLength={12}
            value={form.password}
            onChange={(e) => setForm({ ...form, password: e.target.value })}
          />
        </label>
        <ErrorMessage message={error} />
        <button type="submit" disabled={busy}>
          Create account
        </button>
      </form>
      <p>
        Already registered? <Link to="/login">Sign in</Link>
      </p>
    </section>
  );
}
