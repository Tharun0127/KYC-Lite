import { NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useAppDispatch, useAppSelector } from './hooks';
import { signedOut } from '@features/auth/authSlice';
import { Button } from '@components/Button';
import styles from './AppLayout.module.css';

/**
 * The application shell: masthead, primary navigation, and the routed content.
 *
 * The landmark structure is deliberate. A screen reader user lands on the skip link,
 * then has `banner`, `navigation` and `main` to jump between, which is how someone
 * working through a queue of fifty cases actually navigates.
 */
export function AppLayout() {
  const dispatch = useAppDispatch();
  const navigate = useNavigate();
  const { username, role } = useAppSelector((state) => state.auth);

  const signOut = () => {
    dispatch(signedOut());
    navigate('/login', { replace: true });
  };

  return (
    <div className={styles.shell}>
      <a className="skip-link" href="#main-content">
        Skip to main content
      </a>

      <header className={styles.masthead}>
        <div className={styles.mastheadInner}>
          <div className={styles.brand}>
            <span className={styles.brandMark} aria-hidden="true">
              KYC
            </span>
            <span className={styles.brandName}>
              KYC-Lite
              <span className={styles.brandSub}>Client Onboarding &amp; Sanctions Screening</span>
            </span>
          </div>

          <nav className={styles.nav} aria-label="Primary">
            <NavLink
              to="/applications"
              className={({ isActive }) => (isActive ? styles.navLinkActive : styles.navLink)}
            >
              Applications
            </NavLink>
            {role === 'MAKER' && (
              <NavLink
                to="/applications/new"
                className={({ isActive }) => (isActive ? styles.navLinkActive : styles.navLink)}
              >
                New application
              </NavLink>
            )}
          </nav>

          <div className={styles.session}>
            <span className={styles.user}>
              {username}
              <span className={styles.role}>{role === 'CHECKER' ? 'Checker' : 'Maker'}</span>
            </span>
            <Button variant="ghost" onClick={signOut}>
              Sign out
            </Button>
          </div>
        </div>
      </header>

      <main className={styles.main} id="main-content" tabIndex={-1}>
        <div className={styles.mainInner}>
          <Outlet />
        </div>
      </main>

      <footer className={styles.footer}>
        <div className={styles.mainInner}>
          <p className={styles.footerNote}>
            Demonstration system. Sanctions data is synthetic and must not be relied on for
            any real screening decision.
          </p>
        </div>
      </footer>
    </div>
  );
}
