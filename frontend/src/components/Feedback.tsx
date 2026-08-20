import type { ReactNode } from 'react';
import type { ProblemDetail } from '@domain/domain';
import styles from './Feedback.module.css';

/**
 * Maps the backend's machine-readable error codes onto language a compliance analyst can
 * act on.
 *
 * This is why the API returns an `errorCode` at all: three of these are HTTP 409, and
 * "Conflict" tells the checker nothing about whether to finish their review, reload the
 * page, or escalate the case.
 */
const MESSAGES: Record<string, string> = {
  SEGREGATION_OF_DUTIES_VIOLATION:
    'You prepared this application, so you cannot also decide it. It needs a different checker.',
  UNDISPOSITIONED_HITS:
    'Every screening hit must be marked as a true match or a false positive before approval.',
  SANCTIONS_MATCH_BLOCK:
    'This application carries a confirmed sanctions match and can no longer be approved. It can only be rejected.',
  OPTIMISTIC_LOCK_CONFLICT:
    'Someone else changed this application while you were working on it. Reload the page and try again.',
  APPLICATION_NOT_EDITABLE: 'Only a draft can be edited. This application has already been submitted.',
  NOT_OWNING_MAKER: 'This draft belongs to another maker.',
  INVALID_STATE_TRANSITION: 'That action is not available from the application’s current status.',
  OWNERSHIP_EXCEEDS_100: 'Total beneficial ownership cannot exceed 100 per cent.',
  FORBIDDEN_ROLE: 'Your current role cannot perform that action.',
  UNAUTHENTICATED: 'Your session has ended. Please sign in again.',
  APPLICATION_NOT_FOUND: 'That application no longer exists.',
  HIT_NOT_FOUND: 'That screening hit is not on this application.',
  VALIDATION_FAILED: 'Some of the details supplied are not valid.',
};

interface ErrorAlertProps {
  /** The RTK Query error, whose `data` is an RFC 7807 body. */
  error: unknown;
  fallback?: string;
}

function problemOf(error: unknown): ProblemDetail | undefined {
  if (error && typeof error === 'object' && 'data' in error) {
    const data = (error as { data?: unknown }).data;
    if (data && typeof data === 'object') {
      return data as ProblemDetail;
    }
  }
  return undefined;
}

export function ErrorAlert({ error, fallback = 'Something went wrong.' }: ErrorAlertProps) {
  if (!error) return null;

  const problem = problemOf(error);
  const code = problem?.errorCode;
  const message = (code && MESSAGES[code]) ?? problem?.detail ?? fallback;

  return (
    <div className={`${styles.alert} ${styles.error}`} role="alert">
      <strong className={styles.title}>Unable to continue</strong>
      {message}
      {problem?.violations && problem.violations.length > 0 && (
        <ul className={styles.list}>
          {problem.violations.map((violation) => (
            <li key={`${violation.field}-${violation.message}`}>
              {violation.field}: {violation.message}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

export function WarningAlert({ children }: { children: ReactNode }) {
  return (
    <div className={`${styles.alert} ${styles.warning}`} role="alert">
      {children}
    </div>
  );
}

export function InfoAlert({ children }: { children: ReactNode }) {
  return (
    <div className={`${styles.alert} ${styles.info}`} role="status">
      {children}
    </div>
  );
}

/** A polite loading announcement, so the wait is not silent for a screen reader. */
export function Loading({ label = 'Loading' }: { label?: string }) {
  return (
    <p className={styles.spinner} role="status" aria-live="polite">
      {label}&hellip;
    </p>
  );
}

export function EmptyState({ children }: { children: ReactNode }) {
  return <div className={styles.empty}>{children}</div>;
}
