import { useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router";
import { api, errorMessage } from "../api/client";
import { useAuth } from "../auth";
import { ErrorMessage } from "../components/ErrorMessage";
import { useLinkToken } from "./linkToken";

/** Finishes a registration from the emailed link, with the password chosen when registering. */
export function ConfirmRegistrationPage() {
  const token = useLinkToken();
  const { setMe } = useAuth();
  const navigate = useNavigate();
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const created = await api.POST("/api/auth/register/confirm", { body: { token, password } });
    if (!created.data) {
      setBusy(false);
      setError(errorMessage(created.error, created.response));
      return;
    }
    const login = await api.POST("/api/auth/login", { body: { email: created.data.email, password } });
    setBusy(false);
    if (login.data) {
      setMe(login.data);
      navigate("/", { replace: true });
    } else {
      navigate("/login");
    }
  }

  if (!token) {
    return (
      <section className="narrow">
        <h1>Confirm your account</h1>
        <p>This link is incomplete. Open the link from your email again, or <Link to="/register">register</Link>.</p>
      </section>
    );
  }

  return (
    <section className="narrow">
      <h1>Confirm your account</h1>
      <p>Enter the password you chose when registering to finish creating your account.</p>
      <form onSubmit={submit}>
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
          Create account
        </button>
      </form>
    </section>
  );
}
