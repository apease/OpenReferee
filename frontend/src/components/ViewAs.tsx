import { useEffect, useRef, useState, type FormEvent } from "react";
import { matchPath, useLocation, useNavigate } from "react-router";
import { api, errorMessage, type Schemas } from "../api/client";
import { useAuth } from "../auth";
import { ROLE_LABELS } from "../labels";
import { ErrorMessage } from "./ErrorMessage";

type Role = Schemas["ViewAsRequest"]["role"];

/** Where the administrator was when they began viewing as another role, to return there on exit. */
const RETURN_KEY = "openreferee.viewAsReturn";

/**
 * The administrator's menu for seeing the site as an editor, reviewer or submitter of one venue.
 * The venue of the current page, if any, is chosen to start with.
 */
export function ViewAsMenu() {
  const { setMe } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const menu = useRef<HTMLDetailsElement>(null);
  const [open, setOpen] = useState(false);
  const [venues, setVenues] = useState<Schemas["VenueDto"][]>([]);
  const [venueId, setVenueId] = useState<number | null>(null);
  const [role, setRole] = useState<Role>("EDITOR");
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!open) return;
    void api.GET("/api/venues").then(({ data }) => {
      const list = [...(data ?? [])].sort((a, b) => a.name.localeCompare(b.name));
      setVenues(list);
      const here = Number(matchPath("/venues/:venueId/*", location.pathname)?.params.venueId);
      setVenueId((current) => current ?? list.find((v) => v.id === here)?.id ?? list[0]?.id ?? null);
    });
  }, [open, location.pathname]);

  useEffect(() => {
    if (menu.current) menu.current.open = false;
  }, [location.pathname]);

  async function start(e: FormEvent) {
    e.preventDefault();
    if (venueId == null) return;
    setError(null);
    const { data, error, response } = await api.POST("/api/auth/view-as", { body: { venueId, role } });
    if (!data) {
      setError(errorMessage(error, response));
      return;
    }
    sessionStorage.setItem(RETURN_KEY, location.pathname + location.search);
    setMe(data);
    navigate("/");
  }

  return (
    <details className="view-as-menu" ref={menu} onToggle={(e) => setOpen(e.currentTarget.open)}>
      <summary>View as</summary>
      <form className="view-as-form" onSubmit={start}>
        <p className="hint">See the site as a holder of one role in one venue would, until you exit.</p>
        <label>
          Venue
          <select value={venueId ?? ""} onChange={(e) => setVenueId(Number(e.target.value))} required>
            {venues.map((v) => (
              <option key={v.id} value={v.id}>
                {v.name}
              </option>
            ))}
          </select>
        </label>
        <label>
          Role
          <select value={role} onChange={(e) => setRole(e.target.value as Role)}>
            {(Object.keys(ROLE_LABELS) as Role[]).map((r) => (
              <option key={r} value={r}>
                {ROLE_LABELS[r]}
              </option>
            ))}
          </select>
        </label>
        <ErrorMessage message={error} />
        <button type="submit" disabled={venueId == null}>
          Start viewing
        </button>
      </form>
    </details>
  );
}

/** The banner shown while an administrator views the site as another role, with the way back. */
export function ViewAsBanner({ viewingAs }: { viewingAs: Schemas["ViewAsDto"] }) {
  const { setMe } = useAuth();
  const navigate = useNavigate();
  const [error, setError] = useState<string | null>(null);

  async function exit() {
    setError(null);
    const { data, error, response } = await api.DELETE("/api/auth/view-as");
    if (!data) {
      setError(errorMessage(error, response));
      return;
    }
    const back = sessionStorage.getItem(RETURN_KEY) ?? "/";
    sessionStorage.removeItem(RETURN_KEY);
    setMe(data);
    navigate(back);
  }

  return (
    <div className="view-as-banner" role="status">
      <span>
        Viewing page as <strong>{ROLE_LABELS[viewingAs.role]}</strong> of {viewingAs.venueName}.
        Administrator tools are hidden.
      </span>
      <button type="button" onClick={exit}>
        Exit to administrator
      </button>
      <ErrorMessage message={error} />
    </div>
  );
}
