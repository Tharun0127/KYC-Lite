import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import {
  useApproveApplicationMutation,
  useGetApplicationQuery,
  useRejectApplicationMutation,
  useRetryScreeningMutation,
} from '@app/api';
import { useAppSelector } from '@app/hooks';
import { HitsPanel } from '@features/screening/HitsPanel';
import { RiskBadge } from '@components/RiskBadge';
import { StatusBadge } from '@components/StatusBadge';
import { Button } from '@components/Button';
import { ErrorAlert, InfoAlert, Loading, WarningAlert } from '@components/Feedback';
import styles from './ApplicationDetailPage.module.css';

const money = new Intl.NumberFormat('en-GB', { style: 'currency', currency: 'USD' });
const dateFormat = new Intl.DateTimeFormat('en-GB', {
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
});

/**
 * The case file.
 *
 * A maker sees the data and the score. A checker additionally sees the hits panel and the
 * approve and reject actions, and the approve button is disabled while any hit is open --
 * the server enforces that too, but a button that fails when pressed is a worse
 * experience than one that explains why it cannot be pressed.
 */
export default function ApplicationDetailPage() {
  const { id = '' } = useParams();
  const role = useAppSelector((state) => state.auth.role);
  const username = useAppSelector((state) => state.auth.username);
  const [comment, setComment] = useState('');

  const { data, isLoading, error } = useGetApplicationQuery(id, { skip: !id });
  const [approve, { isLoading: approving, error: approveError }] = useApproveApplicationMutation();
  const [reject, { isLoading: rejecting, error: rejectError }] = useRejectApplicationMutation();
  const [retryScreening, { isLoading: retrying, error: retryError }] = useRetryScreeningMutation();

  if (isLoading) return <Loading label="Loading application" />;
  if (error) return <ErrorAlert error={error} fallback="This application could not be loaded." />;
  if (!data) return null;

  const isChecker = role === 'CHECKER';
  const allHits = data.screeningResults.flatMap((result) => result.hits);
  const pendingHits = allHits.filter((hit) => hit.disposition === 'PENDING').length;
  const trueMatches = allHits.filter((hit) => hit.disposition === 'TRUE_MATCH').length;
  const ownMake = data.makerId === username;
  const decidable = data.status === 'PENDING_APPROVAL';

  const approveBlockedReason = !decidable
    ? 'This application is not awaiting approval.'
    : ownMake
      ? 'You prepared this application, so it needs a different checker.'
      : trueMatches > 0
        ? 'A confirmed sanctions match permanently blocks approval.'
        : pendingHits > 0
          ? `${pendingHits} screening ${pendingHits === 1 ? 'hit is' : 'hits are'} still awaiting a verdict.`
          : null;

  return (
    <section aria-labelledby="case-heading">
      <div className={styles.header}>
        <div>
          <p className={styles.breadcrumb}>
            <Link to="/applications">Applications</Link> / {data.legalName}
          </p>
          <h1 id="case-heading">{data.legalName}</h1>
          <div className={styles.badges}>
            <StatusBadge status={data.status} />
            <RiskBadge
              rating={data.riskRating}
              score={data.riskScore}
              overridden={data.riskAssessment.sanctionsOverride}
            />
          </div>
        </div>
        <Link to={`/applications/${data.id}/audit`} className={styles.auditLink}>
          View audit trail
        </Link>
      </div>

      {data.status === 'SCREENING' && (
        <WarningAlert>
          This application is parked awaiting a sanctions screening result. The screening
          service was unavailable when it was submitted.{' '}
          <Button busy={retrying} onClick={() => retryScreening(data.id)}>
            Retry screening
          </Button>
        </WarningAlert>
      )}
      <ErrorAlert error={retryError} fallback="Screening could not be retried." />

      <div className={styles.columns}>
        <div className={styles.column}>
          <article className={styles.card} aria-labelledby="details-heading">
            <h2 id="details-heading" className={styles.cardTitle}>
              Entity details
            </h2>
            <dl className={styles.definitions}>
              <dt>Entity type</dt>
              <dd>{data.entityType.replace(/_/g, ' ').toLowerCase()}</dd>
              <dt>Country of incorporation</dt>
              <dd>{data.countryOfIncorporation}</dd>
              <dt>Country of operation</dt>
              <dd>{data.countryOfOperation}</dd>
              <dt>Industry</dt>
              <dd>{data.industryCode}</dd>
              <dt>Annual turnover</dt>
              <dd>{money.format(data.annualTurnoverUsd)}</dd>
              <dt>Expected monthly volume</dt>
              <dd>{money.format(data.expectedMonthlyVolumeUsd)}</dd>
              <dt>Ownership layers</dt>
              <dd>{data.ownershipLayers}</dd>
              <dt>Applicant is a PEP</dt>
              <dd>{data.pep ? 'Yes' : 'No'}</dd>
              <dt>Maker</dt>
              <dd>{data.makerId}</dd>
              <dt>Checker</dt>
              <dd>{data.checkerId ?? 'Not yet decided'}</dd>
              <dt>Last updated</dt>
              <dd>
                <time dateTime={data.updatedAt}>
                  {dateFormat.format(new Date(data.updatedAt))}
                </time>
              </dd>
            </dl>
          </article>

          <article className={styles.card} aria-labelledby="ubo-heading">
            <h2 id="ubo-heading" className={styles.cardTitle}>
              Ultimate beneficial owners
            </h2>
            {data.beneficialOwners.length === 0 ? (
              <p className={styles.muted}>No beneficial owners recorded.</p>
            ) : (
              <table className={styles.table}>
                <caption className="visually-hidden">Beneficial owners</caption>
                <thead>
                  <tr>
                    <th scope="col">Name</th>
                    <th scope="col">Nationality</th>
                    <th scope="col">Holding</th>
                    <th scope="col">PEP</th>
                  </tr>
                </thead>
                <tbody>
                  {data.beneficialOwners.map((owner) => (
                    <tr key={owner.id}>
                      <th scope="row">
                        {owner.fullName}
                        {owner.controllingStake && (
                          <span className={styles.tag}>Controlling</span>
                        )}
                      </th>
                      <td>{owner.nationality}</td>
                      <td className={styles.numeric}>{owner.ownershipPercentage}%</td>
                      <td>{owner.pep ? 'Yes' : 'No'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </article>

          <article className={styles.card} aria-labelledby="tax-heading">
            <h2 id="tax-heading" className={styles.cardTitle}>
              Tax residency
            </h2>
            {data.taxResidencies.length === 0 ? (
              <p className={styles.muted}>No tax residencies recorded.</p>
            ) : (
              <table className={styles.table}>
                <caption className="visually-hidden">Tax residencies</caption>
                <thead>
                  <tr>
                    <th scope="col">Country</th>
                    <th scope="col">TIN</th>
                    <th scope="col">CRS</th>
                    <th scope="col">FATCA</th>
                  </tr>
                </thead>
                <tbody>
                  {data.taxResidencies.map((residency) => (
                    <tr key={residency.id}>
                      <th scope="row">{residency.country}</th>
                      <td>{residency.tin}</td>
                      <td>{residency.crsReportable ? 'Reportable' : 'No'}</td>
                      <td>{residency.fatcaReportable ? 'Reportable' : 'No'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </article>
        </div>

        <div className={styles.column}>
          <article className={styles.card} aria-labelledby="risk-heading">
            <h2 id="risk-heading" className={styles.cardTitle}>
              Customer Risk Assessment
            </h2>
            <p className={styles.score}>
              <span className={styles.scoreValue}>{data.riskAssessment.score ?? '—'}</span>
              <span className={styles.scoreOf}>/ 100</span>
            </p>
            {data.riskAssessment.sanctionsOverride && (
              <InfoAlert>
                A confirmed sanctions match has forced this rating to HIGH, regardless of the
                computed score.
              </InfoAlert>
            )}
            <ul className={styles.factors}>
              {data.riskAssessment.factors.map((factor) => (
                <li key={factor.code} className={styles.factor}>
                  <div className={styles.factorHeader}>
                    <span className={styles.factorLabel}>{factor.label}</span>
                    <span className={styles.factorPoints}>
                      {factor.points} <span className={styles.factorWeight}>/ {factor.weight}</span>
                    </span>
                  </div>
                  <div
                    className={styles.meter}
                    role="meter"
                    aria-valuenow={factor.points}
                    aria-valuemin={0}
                    aria-valuemax={factor.weight}
                    aria-label={`${factor.label}: ${factor.points} of ${factor.weight} points`}
                  >
                    <div
                      className={styles.meterFill}
                      style={{ width: `${(factor.points / factor.weight) * 100}%` }}
                    />
                  </div>
                  <p className={styles.factorRationale}>{factor.rationale}</p>
                </li>
              ))}
            </ul>
          </article>

          {isChecker && (
            <article className={styles.card} aria-labelledby="screening-heading">
              <h2 id="screening-heading" className={styles.cardTitle}>
                Sanctions screening
              </h2>
              <HitsPanel
                applicationId={data.id}
                results={data.screeningResults}
                canDisposition={decidable || data.status === 'SCREENING'}
              />
            </article>
          )}

          {isChecker && (
            <article className={styles.card} aria-labelledby="decision-heading">
              <h2 id="decision-heading" className={styles.cardTitle}>
                Decision
              </h2>

              <ErrorAlert
                error={approveError ?? rejectError}
                fallback="The decision could not be recorded."
              />

              {approveBlockedReason && <WarningAlert>{approveBlockedReason}</WarningAlert>}

              <label className={styles.commentLabel} htmlFor="decision-comment">
                Decision rationale
              </label>
              <textarea
                id="decision-comment"
                className={styles.comment}
                rows={3}
                value={comment}
                onChange={(event) => setComment(event.target.value)}
              />

              <div className={styles.decisionActions}>
                <Button
                  variant="primary"
                  busy={approving}
                  disabled={Boolean(approveBlockedReason)}
                  onClick={() => approve({ id: data.id, comment })}
                >
                  Approve
                </Button>
                <Button
                  variant="danger"
                  busy={rejecting}
                  disabled={!decidable || ownMake}
                  onClick={() => reject({ id: data.id, comment })}
                >
                  Reject
                </Button>
              </div>
            </article>
          )}
        </div>
      </div>
    </section>
  );
}
