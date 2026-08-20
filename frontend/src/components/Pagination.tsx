import { Button } from './Button';
import styles from './Pagination.module.css';

interface PaginationProps {
  page: number;
  totalPages: number;
  totalElements: number;
  onPageChange: (page: number) => void;
}

/**
 * Page controls with a live summary.
 *
 * The summary is a live region so a screen reader hears "Page 2 of 5" after the table
 * refreshes, rather than the change happening silently below the focused button.
 */
export function Pagination({ page, totalPages, totalElements, onPageChange }: PaginationProps) {
  const safeTotal = Math.max(totalPages, 1);

  return (
    <nav className={styles.pagination} aria-label="Pagination">
      <p className={styles.summary} aria-live="polite">
        Page {page + 1} of {safeTotal} &middot; {totalElements}{' '}
        {totalElements === 1 ? 'application' : 'applications'}
      </p>
      <div className={styles.controls}>
        <Button onClick={() => onPageChange(page - 1)} disabled={page <= 0}>
          Previous
        </Button>
        <Button onClick={() => onPageChange(page + 1)} disabled={page >= safeTotal - 1}>
          Next
        </Button>
      </div>
    </nav>
  );
}
