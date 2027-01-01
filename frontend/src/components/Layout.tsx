import { useEffect, useRef } from "react";
import { NavLink, Outlet, useLocation, useNavigate } from "react-router";
import { useAuth } from "../auth";
import { ViewAsBanner, ViewAsMenu } from "./ViewAs";

export function Layout() {
  const { me, unread, signOut } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const main = useRef<HTMLElement>(null);
  const firstRender = useRef(true);

  // After navigation, move focus to the content so screen readers announce the new page, and keep
  // the document title in step with the page's main heading as it loads.
  useEffect(() => {
    const el = main.current;
    if (!el) return;
    if (firstRender.current) {
      firstRender.current = false;
    } else {
      window.scrollTo(0, 0);
      el.focus({ preventScroll: true });
    }
    const syncTitle = () => {
      const heading = el.querySelector("h1")?.textContent?.trim();
      document.title = heading ? `${heading} - OpenReferee` : "OpenReferee";
    };
    syncTitle();
    const observer = new MutationObserver(syncTitle);
    observer.observe(el, { childList: true, subtree: true, characterData: true });
    return () => observer.disconnect();
  }, [location.pathname]);

  const viewingAs = me?.viewingAs ?? null;

  return (
    <div className={viewingAs ? "view-as-frame" : undefined}>
      <a href="#main" className="skip-link">
        Skip to main content
      </a>
      {viewingAs && <ViewAsBanner viewingAs={viewingAs} />}
      <header className="topbar">
        <NavLink to="/" className="brand">
          OpenReferee
        </NavLink>
        {me && (
          <nav aria-label="Main">
            <NavLink to="/" end>
              My venues
            </NavLink>
            <NavLink to="/submissions">My submissions</NavLink>
            <NavLink to="/reviews">My reviews</NavLink>
            <NavLink to="/submit">Submit a paper</NavLink>
            {me.systemAdmin && (
              <>
                <NavLink to="/admin/venues">Venues</NavLink>
                <NavLink to="/admin/users">Users</NavLink>
                <NavLink to="/admin/audit">Audit log</NavLink>
                <NavLink to="/admin/reports">Reports</NavLink>
                <ViewAsMenu />
              </>
            )}
            <NavLink to="/notifications">
              Notifications
              {unread > 0 && (
                <span className="badge">
                  {unread}
                  <span className="visually-hidden"> unread</span>
                </span>
              )}
            </NavLink>
            <NavLink to="/account">{me.displayName}</NavLink>
            <button
              type="button"
              className="link"
              onClick={async () => {
                await signOut();
                navigate("/login");
              }}
            >
              Sign out
            </button>
          </nav>
        )}
      </header>
      <main id="main" ref={main} tabIndex={-1}>
        {/* Remount the page when the role changes, so it reloads what that role may see. */}
        <Outlet key={viewingAs ? `${viewingAs.venueId}:${viewingAs.role}` : "self"} />
      </main>
    </div>
  );
}
