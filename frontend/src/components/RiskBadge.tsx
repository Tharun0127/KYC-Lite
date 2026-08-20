import type { RiskRating } from '@domain/domain';
import styles from './Badge.module.css';

interface RiskBadgeProps {
  rating: RiskRating | null;
  score?: number | null;
  /** Set when a confirmed sanctions match forced the rating rather than the score. */
  overridden?: boolean;
}

const CLASS_BY_RATING: Record<RiskRating, string | undefined> = {
  LOW: styles.low,
  MEDIUM: styles.medium,
  HIGH: styles.high,
};

/**
 * The risk rating, always as colour *and* text.
 *
 * A colour-only badge is unreadable to a colour-blind analyst and invisible in a printed
 * case file, so the rating word is always present and the colour is reinforcement.
 */
export function RiskBadge({ rating, score, overridden = false }: RiskBadgeProps) {
  if (!rating) {
    return (
      <span className={`${styles.badge} ${styles.neutral}`} data-testid="risk-badge">
        Not scored
      </span>
    );
  }

  const label = overridden ? `${rating} (sanctions override)` : rating;

  return (
    <span
      className={`${styles.badge} ${CLASS_BY_RATING[rating] ?? ''}`}
      data-testid="risk-badge"
      aria-label={
        score == null
          ? `Risk rating ${label}`
          : `Risk rating ${label}, score ${score} out of 100`
      }
    >
      <span aria-hidden="true">{label}</span>
      {score != null && (
        <span className={styles.score} aria-hidden="true">
          {score}
        </span>
      )}
    </span>
  );
}
