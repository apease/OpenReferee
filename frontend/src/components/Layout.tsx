import { NavLink, Outlet, useNavigate } from "react-router";
import { useAuth } from "../auth";

export function Layout() {
  const { me, unread, signOut } = useAuth();
  const navigate = useNavigate();

  return (
    <>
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
              </>
            )}
            <NavLink to="/notifications" aria-label={`Notifications, ${unread} unread`}>
              Notifications{unread > 0 && <span className="badge">{unread}</span>}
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
      <main>
        <Outlet />
      </main>
    </>
  );
}
