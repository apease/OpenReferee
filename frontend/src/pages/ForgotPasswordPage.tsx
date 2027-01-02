import { useState, type FormEvent } from "react";
import { Link } from "react-router";
import { api, errorMessage } from "../api/client";
import { ErrorMessage } from "../components/ErrorMessage";

/** Asks for a password-reset link, which also starts reopening a locked account. */
export function ForgotPasswordPage() {
  const [email, setEmail] = useState("");
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const { data, error, response } = await api.POST("/api/auth/password-reset", { body: { email } });
    setBusy(false);
    if (data) setNotice(data.message);
    else setError(errorMessage(error, response));
  }

  return (
    <section className="narrow">
      <h1>Reset your password</h1>
      {notice ? (
        <p>{notice}</p>
      ) : (
        <>
          <p>
            Enter your email address and we will send you a link to choose a new password. If your account was locked
            after failed sign-in attempts, an administrator will approve the new password before you can use it.
          </p>
          <form onSubmit={submit}>
            <label>
              Email
              <input type="email" autoComplete="username" required value={email} onChange={(e) => setEmail(e.target.value)} />
            </label>
            <ErrorMessage message={error} />
            <button type="submit" disabled={busy}>
              Send link
            </button>
          </form>
        </>
      )}
      <p>
        <Link to="/login">Back to sign in</Link>
      </p>
    </section>
  );
}
