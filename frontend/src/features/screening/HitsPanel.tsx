import { useDispositionHitMutation } from '@app/api';
import { useAppDispatch, useAppSelector } from '@app/hooks';
import { commentChanged, dispositionSelected, draftCleared, hitExpanded } from './screeningSlice';
import { Button } from '@components/Button';
import { ErrorAlert } from '@components/Feedback';
import type { ScreeningHit, ScreeningResult } from '@domain/domain';
import styles from './HitsPanel.module.css';

interface HitsPanelProps {
  applicationId: string;
  results: ScreeningResult[];
  /** Only a checker may record a verdict; a maker sees the hits read-only. */
  canDisposition: boolean;
}

const DISPOSITION_LABELS = {
  PENDING: 'Awaiting review',
  TRUE_MATCH: 'True match',
  FALSE_POSITIVE: 'False positive',
} as const;

/**
 * The sanctions hits panel.
 *
 * A verdict needs a written rationale, so the comment box is mandatory before either
 * button will commit. Marking a hit as a true match is presented as the consequential
 * action it is: it permanently blocks approval, and the panel says so before the click
 * rather than after it.
 */
export function HitsPanel({ applicationId, results, canDisposition }: HitsPanelProps) {
  const dispatch = useAppDispatch();
  const { drafts, expandedHitId } = useAppSelector((state) => state.screening);
  const [disposition, { isLoading, error }] = useDispositionHitMutation();

  const allHits = results.flatMap((result) => result.hits);
  const pendingCount = allHits.filter((hit) => hit.disposition === 'PENDING').length;

  if (results.length === 0) {
    return (
      <p className={styles.clear}>
        This application has not been screened yet.
      </p>
    );
  }

  if (allHits.length === 0) {
    return (
      <p className={styles.clear}>
        Screening returned no matches. The entity and every beneficial owner are clear
        against the loaded sanctions lists.
      </p>
    );
  }

  const commit = async (hit: ScreeningHit) => {
    const draft = drafts[hit.id];
    if (!draft?.disposition || draft.comment.trim().length === 0) {
      return;
    }
    const result = await disposition({
      applicationId,
      hitId: hit.id,
      disposition: draft.disposition,
      comment: draft.comment.trim(),
    })
      .unwrap()
      .catch(() => null);

    if (result) {
      dispatch(draftCleared(hit.id));
    }
  };

  return (
    <div className={styles.panel}>
      <div className={styles.summary} aria-live="polite">
        {allHits.length} {allHits.length === 1 ? 'hit' : 'hits'}
        {pendingCount > 0 ? `, ${pendingCount} awaiting a verdict` : ', all dispositioned'}
      </div>

      <ErrorAlert error={error} fallback="The verdict could not be recorded." />

      <ul className={styles.list}>
        {allHits.map((hit) => {
          const draft = drafts[hit.id] ?? { disposition: null, comment: '' };
          const expanded = expandedHitId === hit.id;
          const commentMissing = Boolean(draft.disposition) && draft.comment.trim().length === 0;

          return (
            <li key={hit.id} className={styles.hit}>
              <div className={styles.hitHeader}>
                <div>
                  <h3 className={styles.hitName}>{hit.matchedName}</h3>
                  <p className={styles.hitMeta}>
                    matched against <strong>{hit.subjectName}</strong> &middot; {hit.listSource}{' '}
                    &middot; ref {hit.sourceUid}
                  </p>
                </div>
                <div className={styles.hitScore}>
                  <span
                    className={hit.matchScore >= 95 ? styles.scoreHigh : styles.scoreMedium}
                    aria-label={`Match score ${hit.matchScore} out of 100`}
                  >
                    {hit.matchScore}
                  </span>
                  <span
                    className={
                      hit.disposition === 'TRUE_MATCH'
                        ? styles.verdictTrue
                        : hit.disposition === 'FALSE_POSITIVE'
                          ? styles.verdictFalse
                          : styles.verdictPending
                    }
                  >
                    {DISPOSITION_LABELS[hit.disposition]}
                  </span>
                </div>
              </div>

              {hit.programs.length > 0 && (
                <p className={styles.programs}>
                  <span className={styles.programsLabel}>Programmes:</span>{' '}
                  {hit.programs.join(', ')}
                </p>
              )}

              {hit.disposition !== 'PENDING' && (
                <p className={styles.recorded}>
                  {DISPOSITION_LABELS[hit.disposition]} by {hit.dispositionedBy}
                  {hit.dispositionComment ? ` — “${hit.dispositionComment}”` : ''}
                </p>
              )}

              {canDisposition && hit.disposition === 'PENDING' && (
                <>
                  <Button
                    variant="ghost"
                    aria-expanded={expanded}
                    aria-controls={`hit-form-${hit.id}`}
                    onClick={() => dispatch(hitExpanded(expanded ? null : hit.id))}
                  >
                    {expanded ? 'Cancel' : 'Record a verdict'}
                    <span className="visually-hidden"> for {hit.matchedName}</span>
                  </Button>

                  {expanded && (
                    <div className={styles.form} id={`hit-form-${hit.id}`}>
                      <fieldset className={styles.verdictFieldset}>
                        <legend className={styles.verdictLegend}>Verdict</legend>
                        <label className={styles.verdictOption}>
                          <input
                            type="radio"
                            name={`verdict-${hit.id}`}
                            value="FALSE_POSITIVE"
                            checked={draft.disposition === 'FALSE_POSITIVE'}
                            onChange={() =>
                              dispatch(
                                dispositionSelected({
                                  hitId: hit.id,
                                  disposition: 'FALSE_POSITIVE',
                                }),
                              )
                            }
                          />
                          False positive
                        </label>
                        <label className={styles.verdictOption}>
                          <input
                            type="radio"
                            name={`verdict-${hit.id}`}
                            value="TRUE_MATCH"
                            checked={draft.disposition === 'TRUE_MATCH'}
                            onChange={() =>
                              dispatch(
                                dispositionSelected({ hitId: hit.id, disposition: 'TRUE_MATCH' }),
                              )
                            }
                          />
                          True match
                        </label>
                      </fieldset>

                      {draft.disposition === 'TRUE_MATCH' && (
                        <p className={styles.warning} role="alert">
                          Recording a true match forces the application to HIGH risk and
                          permanently blocks approval.
                        </p>
                      )}

                      <label className={styles.commentLabel} htmlFor={`comment-${hit.id}`}>
                        Rationale
                      </label>
                      <textarea
                        id={`comment-${hit.id}`}
                        className={styles.comment}
                        rows={3}
                        value={draft.comment}
                        aria-describedby={commentMissing ? `comment-error-${hit.id}` : undefined}
                        aria-invalid={commentMissing || undefined}
                        onChange={(event) =>
                          dispatch(
                            commentChanged({ hitId: hit.id, comment: event.target.value }),
                          )
                        }
                      />
                      {commentMissing && (
                        <span
                          className={styles.commentError}
                          id={`comment-error-${hit.id}`}
                          role="alert"
                        >
                          A written rationale is required before a verdict can be recorded.
                        </span>
                      )}

                      <Button
                        variant="primary"
                        busy={isLoading}
                        disabled={!draft.disposition || draft.comment.trim().length === 0}
                        onClick={() => commit(hit)}
                      >
                        Save verdict
                      </Button>
                    </div>
                  )}
                </>
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}
