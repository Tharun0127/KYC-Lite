import { Link } from 'react-router-dom';
import { useListApplicationsQuery } from '@app/api';
import { useAppDispatch, useAppSelector } from '@app/hooks';
import {
  filtersCleared,
  pageChanged,
  riskFilterChanged,
  searchChanged,
  statusFilterChanged,
} from './applicationsSlice';
import { RiskBadge } from '@components/RiskBadge';
import { StatusBadge } from '@components/StatusBadge';
import { Button } from '@components/Button';
import { Pagination } from '@components/Pagination';
import { EmptyState, ErrorAlert, Loading } from '@components/Feedback';
import type { ApplicationStatus, RiskRating } from '@domain/domain';
import styles from './ApplicationsListPage.module.css';

const STATUSES: ApplicationStatus[] = [
  'DRAFT',
  'SUBMITTED',
  'SCREENING',
  'PENDING_APPROVAL',
  'APPROVED',
  'REJECTED',
];

const RATINGS: RiskRating[] = ['LOW', 'MEDIUM', 'HIGH'];

const dateFormat = new Intl.DateTimeFormat('en-GB', {
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
});

/**
 * The applications queue.
 *
 * The table is a real `<table>` with a caption and scoped headers, because that is what
 * lets a screen reader announce "Risk rating, HIGH" when the user arrives at a cell.
 * Filters live in the Redux slice rather than in the URL to keep the page focused; a
 * production version would mirror them into the query string for shareable links.
 */
export default function ApplicationsListPage() {
  const dispatch = useAppDispatch();
  const { filters, page } = useAppSelector((state) => state.applications);
  const role = useAppSelector((state) => state.auth.role);

  const { data, isLoading, isFetching, error } = useListApplicationsQuery({
    status: filters.status,
    riskRating: filters.riskRating,
    q: filters.q,
    page,
    size: 20,
  });

  const hasFilters = Boolean(filters.status || filters.riskRating || filters.q);

  return (
    <section aria-labelledby="queue-heading">
      <div className={styles.header}>
        <div>
          <h1 id="queue-heading">Applications</h1>
          <p className={styles.subtitle}>
            {role === 'CHECKER'
              ? 'Review submitted cases, disposition sanctions hits and decide.'
              : 'Prepare client applications and submit them for approval.'}
          </p>
        </div>
        {role === 'MAKER' && (
          <Link to="/applications/new" className={styles.newLink}>
            New application
          </Link>
        )}
      </div>

      <form className={styles.filters} role="search" aria-label="Filter applications">
        <div className={styles.filterField}>
          <label className={styles.filterLabel} htmlFor="filter-status">
            Status
          </label>
          <select
            id="filter-status"
            className={styles.select}
            value={filters.status}
            onChange={(event) =>
              dispatch(statusFilterChanged(event.target.value as ApplicationStatus | ''))
            }
          >
            <option value="">All statuses</option>
            {STATUSES.map((status) => (
              <option key={status} value={status}>
                {status.replace(/_/g, ' ').toLowerCase()}
              </option>
            ))}
          </select>
        </div>

        <div className={styles.filterField}>
          <label className={styles.filterLabel} htmlFor="filter-rating">
            Risk rating
          </label>
          <select
            id="filter-rating"
            className={styles.select}
            value={filters.riskRating}
            onChange={(event) =>
              dispatch(riskFilterChanged(event.target.value as RiskRating | ''))
            }
          >
            <option value="">All ratings</option>
            {RATINGS.map((rating) => (
              <option key={rating} value={rating}>
                {rating.toLowerCase()}
              </option>
            ))}
          </select>
        </div>

        <div className={styles.filterFieldWide}>
          <label className={styles.filterLabel} htmlFor="filter-search">
            Legal name
          </label>
          <input
            id="filter-search"
            className={styles.input}
            type="search"
            placeholder="Search by legal name"
            value={filters.q}
            onChange={(event) => dispatch(searchChanged(event.target.value))}
          />
        </div>

        <Button onClick={() => dispatch(filtersCleared())} disabled={!hasFilters}>
          Clear filters
        </Button>
      </form>

      <ErrorAlert error={error} fallback="The applications queue could not be loaded." />

      {isLoading ? (
        <Loading label="Loading applications" />
      ) : !data || data.content.length === 0 ? (
        <EmptyState>
          {hasFilters
            ? 'No applications match these filters.'
            : 'No applications yet. A maker can create the first one.'}
        </EmptyState>
      ) : (
        <>
          <div className={styles.tableWrapper} aria-busy={isFetching}>
            <table className={styles.table}>
              <caption className="visually-hidden">
                Client applications, {data.totalElements} in total, page {data.page + 1} of{' '}
                {Math.max(data.totalPages, 1)}
              </caption>
              <thead>
                <tr>
                  <th scope="col">Legal name</th>
                  <th scope="col">Jurisdiction</th>
                  <th scope="col">Status</th>
                  <th scope="col">Risk</th>
                  <th scope="col">Open hits</th>
                  <th scope="col">Maker</th>
                  <th scope="col">Updated</th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((application) => (
                  <tr key={application.id}>
                    <th scope="row" className={styles.nameCell}>
                      <Link to={`/applications/${application.id}`}>{application.legalName}</Link>
                      <span className={styles.entityType}>
                        {application.entityType.replace(/_/g, ' ').toLowerCase()}
                      </span>
                    </th>
                    <td>{application.countryOfIncorporation}</td>
                    <td>
                      <StatusBadge status={application.status} />
                    </td>
                    <td>
                      <RiskBadge rating={application.riskRating} score={application.riskScore} />
                    </td>
                    <td className={styles.numeric}>
                      {application.pendingHits > 0 ? (
                        <span className={styles.pendingHits}>{application.pendingHits}</span>
                      ) : (
                        <span aria-label="No open hits">&mdash;</span>
                      )}
                    </td>
                    <td>{application.makerId}</td>
                    <td>
                      <time dateTime={application.updatedAt}>
                        {dateFormat.format(new Date(application.updatedAt))}
                      </time>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <Pagination
            page={data.page}
            totalPages={data.totalPages}
            totalElements={data.totalElements}
            onPageChange={(next) => dispatch(pageChanged(next))}
          />
        </>
      )}
    </section>
  );
}
