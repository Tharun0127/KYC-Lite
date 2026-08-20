import { Link, useParams } from 'react-router-dom';
import { useGetAuditTrailQuery } from '@app/api';
import { EmptyState, ErrorAlert, Loading } from '@components/Feedback';
import type { AuditEventType } from '@domain/domain';
import styles from './AuditTimelinePage.module.css';

const EVENT_LABELS: Record<AuditEventType, string> = {
  APPLICATION_CREATED: 'Application created',
  APPLICATION_UPDATED: 'Application updated',
  APPLICATION_SUBMITTED: 'Submitted for approval',
  SCREENING_COMPLETED: 'Screening completed',
  SCREENING_DEFERRED: 'Screening deferred',
  RISK_ASSESSED: 'Risk assessed',
  HIT_DISPOSITIONED: 'Screening hit dispositioned',
  APPLICATION_APPROVED: 'Approved',
  APPLICATION_REJECTED: 'Rejected',
};

const dateFormat = new Intl.DateTimeFormat('en-GB', {
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
});

/** Pretty-prints the journalled payload, falling back to the raw text if it is not JSON. */
function formatPayload(payload: string): string {
  try {
    return JSON.stringify(JSON.parse(payload), null, 2);
  } catch {
    return payload;
  }
}

/**
 * The audit trail as a vertical timeline, oldest first.
 *
 * It reads as a narrative because that is how it gets used: someone asks "who approved
 * this and what did they see", and the answer has to be legible without a database
 * client. The underlying rows are append-only and enforced as such by a database
 * trigger, so what is shown here is what happened.
 */
export default function AuditTimelinePage() {
  const { id = '' } = useParams();
  const { data, isLoading, error } = useGetAuditTrailQuery({ id }, { skip: !id });

  if (isLoading) return <Loading label="Loading audit trail" />;
  if (error) return <ErrorAlert error={error} fallback="The audit trail could not be loaded." />;

  return (
    <section aria-labelledby="audit-heading">
      <div className={styles.header}>
        <p className={styles.breadcrumb}>
          <Link to="/applications">Applications</Link> /{' '}
          <Link to={`/applications/${id}`}>Case</Link> / Audit trail
        </p>
        <h1 id="audit-heading">Audit trail</h1>
        <p className={styles.subtitle}>
          Every state change and every hit disposition, in the order they happened. These
          records are append-only and cannot be altered.
        </p>
      </div>

      {!data || data.content.length === 0 ? (
        <EmptyState>No audit events have been recorded for this application.</EmptyState>
      ) : (
        <ol className={styles.timeline}>
          {data.content.map((event) => (
            <li key={event.id} className={styles.event}>
              <span
                className={
                  event.eventType === 'APPLICATION_APPROVED'
                    ? styles.markerApproved
                    : event.eventType === 'APPLICATION_REJECTED'
                      ? styles.markerRejected
                      : styles.marker
                }
                aria-hidden="true"
              />
              <div className={styles.card}>
                <div className={styles.eventHeader}>
                  <h2 className={styles.eventType}>{EVENT_LABELS[event.eventType]}</h2>
                  <time className={styles.eventTime} dateTime={event.occurredAt}>
                    {dateFormat.format(new Date(event.occurredAt))}
                  </time>
                </div>

                <p className={styles.actor}>
                  {event.actorId} &middot; {event.actorRole === 'CHECKER' ? 'Checker' : 'Maker'}
                </p>

                {(event.fromStatus || event.toStatus) && (
                  <p className={styles.transition}>
                    {event.fromStatus ?? 'New'} &rarr; <strong>{event.toStatus ?? '—'}</strong>
                  </p>
                )}

                {event.payloadJson && (
                  <details>
                    <summary className={styles.summary}>What was submitted</summary>
                    <pre className={styles.payload}>{formatPayload(event.payloadJson)}</pre>
                  </details>
                )}
              </div>
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}
