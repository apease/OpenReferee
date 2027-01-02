import { useState, type FormEvent } from "react";
import { Link } from "react-router";
import { api, errorMessage } from "../api/client";
import { ErrorMessage } from "../components/ErrorMessage";

/** Starts a registration; the account is created from the emailed link. */
export function RegisterPage() {
  const [form, setForm] = useState({ email: "", displayName: "", password: "" });
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const { data, error, response } = await api.POST("/api/auth/register", { body: form });
    setBusy(false);
    if (data) setNotice(data.message);
    else setError(errorMessage(error, response));
  }

  if (notice) {
    return (
      <section className="narrow">
        <h1>Check your email</h1>
        <p>{notice}</p>
        <p>
          Open the link in the message and enter the password you just chose to finish creating your account. The
          link expires in 24 hours.
        </p>
      </section>
    );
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
