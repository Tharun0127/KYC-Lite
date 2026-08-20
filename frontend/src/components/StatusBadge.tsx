import type { ApplicationStatus } from '@domain/domain';
import styles from './Badge.module.css';

const LABELS: Record<ApplicationStatus, string> = {
  DRAFT: 'Draft',
  SUBMITTED: 'Submitted',
  SCREENING: 'Screening',
  PENDING_APPROVAL: 'Pending approval',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
};

/** The lifecycle status, in sentence case rather than the raw enum. */
export function StatusBadge({ status }: { status: ApplicationStatus }) {
  const variant =
    status === 'APPROVED' ? styles.low : status === 'REJECTED' ? styles.high : styles.neutral;

  return (
    <span className={`${styles.badge} ${variant}`} data-testid="status-badge">
      {LABELS[status]}
    </span>
  );
}
