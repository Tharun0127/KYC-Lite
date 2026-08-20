import { useState } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { useLoginMutation } from '@app/api';
import { useAppDispatch, useAppSelector } from '@app/hooks';
import { signedIn } from './authSlice';
import { Button } from '@components/Button';
import { Field } from '@components/Field';
import { ErrorAlert, WarningAlert } from '@components/Feedback';
import type { Role } from '@domain/domain';
import styles from './LoginPage.module.css';

const ROLES: Array<{ value: Role; name: string; hint: string }> = [
  { value: 'MAKER', name: 'Maker', hint: 'Prepares and submits client applications' },
  { value: 'CHECKER', name: 'Checker', hint: 'Reviews hits and approves or rejects' },
];

/**
 * Sign-in.
 *
 * There is no password, and the screen says so. Pretending otherwise would be worse than
 * the shortcut itself: anyone evaluating this needs to see immediately which parts are
 * real and which stand in for a corporate identity provider.
 */
export default function LoginPage() {
  const dispatch = useAppDispatch();
  const navigate = useNavigate();
  const location = useLocation();
  const { token, expired } = useAppSelector((state) => state.auth);

  const [username, setUsername] = useState('');
  const [role, setRole] = useState<Role>('MAKER');
  const [touched, setTouched] = useState(false);
  const [login, { isLoading, error }] = useLoginMutation();

  const destination = (location.state as { from?: string } | null)?.from ?? '/applications';
  if (token) {
    return <Navigate to={destination} replace />;
  }

  const usernameError =
    touched && username.trim().length === 0 ? 'Enter the username you are acting as' : undefined;

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (username.trim().length === 0) {
      return;
    }
    const result = await login({ username: username.trim(), role }).unwrap().catch(() => null);
    if (result) {
      dispatch(signedIn(result));
      navigate(destination, { replace: true });
    }
  };

  return (
    <div className={styles.page}>
      <main className={styles.card}>
        <div className={styles.brand}>
          <span className={styles.brandMark} aria-hidden="true">
            KYC
          </span>
          <div>
            <h1 className={styles.title}>KYC-Lite</h1>
            <p className={styles.subtitle}>Client Onboarding &amp; Sanctions Screening</p>
          </div>
        </div>

        {expired && (
          <WarningAlert>Your session has ended. Please sign in again.</WarningAlert>
        )}
        <ErrorAlert error={error} fallback="Sign-in failed. Please try again." />

        <form onSubmit={submit} noValidate>
          <Field
            label="Username"
            required
            hint="Any username is accepted; this stands in for a corporate directory."
            error={usernameError}
          >
            {(props) => (
              <input
                {...props}
                type="text"
                autoComplete="username"
                value={username}
                onBlur={() => setTouched(true)}
                onChange={(event) => setUsername(event.target.value)}
              />
            )}
          </Field>

          <fieldset className={styles.fieldset}>
            <legend className={styles.legend}>Act as</legend>
            <div className={styles.roles}>
              {ROLES.map((option) => (
                <label
                  key={option.value}
                  className={role === option.value ? styles.roleOptionSelected : styles.roleOption}
                >
                  <input
                    type="radio"
                    name="role"
                    value={option.value}
                    checked={role === option.value}
                    onChange={() => setRole(option.value)}
                  />
                  <span className={styles.roleText}>
                    <span className={styles.roleName}>{option.name}</span>
                    <span className={styles.roleHint}>{option.hint}</span>
                  </span>
                </label>
              ))}
            </div>
          </fieldset>

          <Button type="submit" variant="primary" busy={isLoading} className={styles.submit}>
            {isLoading ? 'Signing in' : 'Sign in'}
          </Button>
        </form>

        <p className={styles.note}>
          No password is checked. Authentication is a deliberate stand-in so the
          maker-checker controls can be exercised end to end; see the README.
        </p>
      </main>
    </div>
  );
}
