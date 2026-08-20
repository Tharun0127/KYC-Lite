import { useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  useCreateApplicationMutation,
  useGetCountriesQuery,
  useGetIndustriesQuery,
  useSubmitApplicationMutation,
} from '@app/api';
import { useAppDispatch, useAppSelector } from '@app/hooks';
import { wizardReset, wizardStepChanged } from './applicationsSlice';
import {
  STEPS,
  emptyDraft,
  emptyOwner,
  emptyResidency,
  toPayload,
  totalOwnership,
  validateStep,
  type Errors,
  type WizardDraft,
} from './wizardModel';
import { Button } from '@components/Button';
import { CheckboxField, Field } from '@components/Field';
import { ErrorAlert, Loading, WarningAlert } from '@components/Feedback';
import styles from './ApplicationWizardPage.module.css';

const ENTITY_TYPES = [
  { value: 'SOLE_PROPRIETOR', label: 'Sole proprietor' },
  { value: 'PRIVATE_LIMITED', label: 'Private limited company' },
  { value: 'PUBLIC_LISTED', label: 'Publicly listed company' },
  { value: 'PARTNERSHIP', label: 'Partnership' },
  { value: 'TRUST', label: 'Trust' },
  { value: 'NGO', label: 'Non-governmental organisation' },
] as const;

const money = new Intl.NumberFormat('en-GB', { style: 'currency', currency: 'USD' });

/**
 * The four-step new-application wizard.
 *
 * Each step validates before it will let the maker move on, and the step indicator
 * carries `aria-current` so a screen reader user always knows which of the four they are
 * on. Submitting creates the draft and then submits it in one action, because a maker
 * who has just filled in four screens means to send the case, not to leave it sitting.
 */
export default function ApplicationWizardPage() {
  const dispatch = useAppDispatch();
  const navigate = useNavigate();
  const step = useAppSelector((state) => state.applications.wizardStep);

  const [draft, setDraft] = useState<WizardDraft>(emptyDraft);
  const [showErrors, setShowErrors] = useState(false);

  const { data: countries, isLoading: countriesLoading } = useGetCountriesQuery();
  const { data: industries, isLoading: industriesLoading } = useGetIndustriesQuery();
  const [createApplication, { isLoading: creating, error: createError }] =
    useCreateApplicationMutation();
  const [submitApplication, { isLoading: submitting, error: submitError }] =
    useSubmitApplicationMutation();

  const errors: Errors = useMemo(() => validateStep(step, draft), [step, draft]);
  const visibleErrors: Errors = showErrors ? errors : {};
  const ownershipTotal = totalOwnership(draft.beneficialOwners);

  const update = (patch: Partial<WizardDraft>) => setDraft((current) => ({ ...current, ...patch }));

  const goTo = (next: number) => {
    setShowErrors(false);
    dispatch(wizardStepChanged(next));
  };

  const goNext = () => {
    if (Object.keys(errors).length > 0) {
      setShowErrors(true);
      return;
    }
    goTo(Math.min(step + 1, STEPS.length - 1));
  };

  const goBack = () => goTo(Math.max(step - 1, 0));

  const submit = async () => {
    const allErrors = validateStep(STEPS.length - 1, draft);
    if (Object.keys(allErrors).length > 0) {
      setShowErrors(true);
      return;
    }
    const created = await createApplication(toPayload(draft)).unwrap().catch(() => null);
    if (!created) return;

    await submitApplication(created.id).unwrap().catch(() => null);
    dispatch(wizardReset());
    navigate(`/applications/${created.id}`);
  };

  if (countriesLoading || industriesLoading) {
    return <Loading label="Loading reference data" />;
  }

  return (
    <section aria-labelledby="wizard-heading">
      <h1 id="wizard-heading">New client application</h1>
      <p className={styles.subtitle}>
        Four steps: the entity, its beneficial owners, its tax residencies, then review.
      </p>

      <ol className={styles.steps} aria-label="Application steps">
        {STEPS.map((title, index) => (
          <li
            key={title}
            className={
              index === step ? styles.stepCurrent : index < step ? styles.stepDone : styles.step
            }
            aria-current={index === step ? 'step' : undefined}
          >
            <span className={styles.stepNumber} aria-hidden="true">
              {index + 1}
            </span>
            <span className={styles.stepTitle}>
              <span className="visually-hidden">
                Step {index + 1} of {STEPS.length}:{' '}
              </span>
              {title}
            </span>
          </li>
        ))}
      </ol>

      <ErrorAlert error={createError ?? submitError} fallback="The application could not be saved." />

      <div className={styles.panel}>
        {step === 0 && (
          <fieldset className={styles.fieldset}>
            <legend className={styles.legend}>Entity details</legend>
            <div className={styles.grid}>
              <Field label="Registered legal name" required error={visibleErrors.legalName}>
                {(props) => (
                  <input
                    {...props}
                    type="text"
                    value={draft.legalName}
                    onChange={(event) => update({ legalName: event.target.value })}
                  />
                )}
              </Field>

              <Field label="Entity type" required>
                {(props) => (
                  <select
                    {...props}
                    value={draft.entityType}
                    onChange={(event) =>
                      update({ entityType: event.target.value as WizardDraft['entityType'] })
                    }
                  >
                    {ENTITY_TYPES.map((option) => (
                      <option key={option.value} value={option.value}>
                        {option.label}
                      </option>
                    ))}
                  </select>
                )}
              </Field>

              <Field
                label="Country of incorporation"
                required
                error={visibleErrors.countryOfIncorporation}
                hint="Jurisdiction risk is the heaviest single factor in the assessment."
              >
                {(props) => (
                  <select
                    {...props}
                    value={draft.countryOfIncorporation}
                    onChange={(event) => update({ countryOfIncorporation: event.target.value })}
                  >
                    <option value="">Select a country</option>
                    {countries?.map((country) => (
                      <option key={country.code} value={country.code}>
                        {country.name}
                        {country.fatfStatus !== 'NONE' ? ' (FATF listed)' : ''}
                      </option>
                    ))}
                  </select>
                )}
              </Field>

              <Field
                label="Principal country of operation"
                required
                error={visibleErrors.countryOfOperation}
              >
                {(props) => (
                  <select
                    {...props}
                    value={draft.countryOfOperation}
                    onChange={(event) => update({ countryOfOperation: event.target.value })}
                  >
                    <option value="">Select a country</option>
                    {countries?.map((country) => (
                      <option key={country.code} value={country.code}>
                        {country.name}
                        {country.fatfStatus !== 'NONE' ? ' (FATF listed)' : ''}
                      </option>
                    ))}
                  </select>
                )}
              </Field>

              <Field label="Industry" required error={visibleErrors.industryCode}>
                {(props) => (
                  <select
                    {...props}
                    value={draft.industryCode}
                    onChange={(event) => update({ industryCode: event.target.value })}
                  >
                    <option value="">Select an industry</option>
                    {industries?.map((industry) => (
                      <option key={industry.code} value={industry.code}>
                        {industry.description}
                      </option>
                    ))}
                  </select>
                )}
              </Field>

              <Field
                label="Ownership layers"
                required
                hint="How many corporate layers sit above the applicant."
                error={visibleErrors.ownershipLayers}
              >
                {(props) => (
                  <input
                    {...props}
                    type="number"
                    min={1}
                    max={20}
                    value={draft.ownershipLayers}
                    onChange={(event) => update({ ownershipLayers: event.target.value })}
                  />
                )}
              </Field>

              <Field label="Annual turnover (USD)" required error={visibleErrors.annualTurnoverUsd}>
                {(props) => (
                  <input
                    {...props}
                    type="number"
                    min={0}
                    step="0.01"
                    inputMode="decimal"
                    value={draft.annualTurnoverUsd}
                    onChange={(event) => update({ annualTurnoverUsd: event.target.value })}
                  />
                )}
              </Field>

              <Field
                label="Expected monthly volume (USD)"
                required
                error={visibleErrors.expectedMonthlyVolumeUsd}
              >
                {(props) => (
                  <input
                    {...props}
                    type="number"
                    min={0}
                    step="0.01"
                    inputMode="decimal"
                    value={draft.expectedMonthlyVolumeUsd}
                    onChange={(event) => update({ expectedMonthlyVolumeUsd: event.target.value })}
                  />
                )}
              </Field>
            </div>

            <CheckboxField
              label="The applicant is a politically exposed person"
              checked={draft.pep}
              onChange={(pep) => update({ pep })}
            />
          </fieldset>
        )}

        {step === 1 && (
          <fieldset className={styles.fieldset}>
            <legend className={styles.legend}>Ultimate beneficial owners</legend>

            {/*
              Before the maker tries to continue, the warning states the running total so
              they can see how far over they are. Once they have tried, it states the rule
              that blocked them.
            */}
            {(ownershipTotal > 100 || visibleErrors.totalOwnership) && (
              <WarningAlert>
                {visibleErrors.totalOwnership ??
                  `Total beneficial ownership is ${ownershipTotal.toFixed(2)} per cent, which exceeds 100 per cent. Correct the holdings before continuing.`}
              </WarningAlert>
            )}

            {draft.beneficialOwners.map((owner, index) => (
              <div key={owner.key} className={styles.row}>
                <div className={styles.rowHeader}>
                  <h3 className={styles.rowTitle}>Beneficial owner {index + 1}</h3>
                  <Button
                    variant="ghost"
                    onClick={() =>
                      update({
                        beneficialOwners: draft.beneficialOwners.filter((_, i) => i !== index),
                      })
                    }
                    disabled={draft.beneficialOwners.length === 1}
                  >
                    Remove
                    <span className="visually-hidden"> beneficial owner {index + 1}</span>
                  </Button>
                </div>

                <div className={styles.grid}>
                  <Field
                    label="Full legal name"
                    required
                    error={visibleErrors[`owner.${index}.fullName`]}
                  >
                    {(props) => (
                      <input
                        {...props}
                        type="text"
                        value={owner.fullName}
                        onChange={(event) =>
                          update({
                            beneficialOwners: draft.beneficialOwners.map((current, i) =>
                              i === index ? { ...current, fullName: event.target.value } : current,
                            ),
                          })
                        }
                      />
                    )}
                  </Field>

                  <Field
                    label="Date of birth"
                    required
                    error={visibleErrors[`owner.${index}.dateOfBirth`]}
                  >
                    {(props) => (
                      <input
                        {...props}
                        type="date"
                        value={owner.dateOfBirth}
                        onChange={(event) =>
                          update({
                            beneficialOwners: draft.beneficialOwners.map((current, i) =>
                              i === index
                                ? { ...current, dateOfBirth: event.target.value }
                                : current,
                            ),
                          })
                        }
                      />
                    )}
                  </Field>

                  <Field
                    label="Nationality"
                    required
                    error={visibleErrors[`owner.${index}.nationality`]}
                  >
                    {(props) => (
                      <select
                        {...props}
                        value={owner.nationality}
                        onChange={(event) =>
                          update({
                            beneficialOwners: draft.beneficialOwners.map((current, i) =>
                              i === index
                                ? { ...current, nationality: event.target.value }
                                : current,
                            ),
                          })
                        }
                      >
                        <option value="">Select a nationality</option>
                        {countries?.map((country) => (
                          <option key={country.code} value={country.code}>
                            {country.name}
                          </option>
                        ))}
                      </select>
                    )}
                  </Field>

                  <Field
                    label="Ownership percentage"
                    required
                    hint="A holding of 25 per cent or more is a controlling stake."
                    error={visibleErrors[`owner.${index}.ownershipPercentage`]}
                  >
                    {(props) => (
                      <input
                        {...props}
                        type="number"
                        min={0}
                        max={100}
                        step="0.01"
                        inputMode="decimal"
                        value={owner.ownershipPercentage}
                        onChange={(event) =>
                          update({
                            beneficialOwners: draft.beneficialOwners.map((current, i) =>
                              i === index
                                ? { ...current, ownershipPercentage: event.target.value }
                                : current,
                            ),
                          })
                        }
                      />
                    )}
                  </Field>
                </div>

                <CheckboxField
                  label="This owner is a politically exposed person"
                  checked={owner.pep}
                  onChange={(pep) =>
                    update({
                      beneficialOwners: draft.beneficialOwners.map((current, i) =>
                        i === index ? { ...current, pep } : current,
                      ),
                    })
                  }
                />
              </div>
            ))}

            <div className={styles.rowActions}>
              <Button
                onClick={() =>
                  update({ beneficialOwners: [...draft.beneficialOwners, emptyOwner()] })
                }
              >
                Add beneficial owner
              </Button>
              <p className={styles.total} aria-live="polite">
                Total ownership: <strong>{ownershipTotal.toFixed(2)}%</strong>
              </p>
            </div>
          </fieldset>
        )}

        {step === 2 && (
          <fieldset className={styles.fieldset}>
            <legend className={styles.legend}>Tax residency (FATCA and CRS)</legend>

            {draft.taxResidencies.map((residency, index) => (
              <div key={residency.key} className={styles.row}>
                <div className={styles.rowHeader}>
                  <h3 className={styles.rowTitle}>Tax residency {index + 1}</h3>
                  <Button
                    variant="ghost"
                    onClick={() =>
                      update({
                        taxResidencies: draft.taxResidencies.filter((_, i) => i !== index),
                      })
                    }
                    disabled={draft.taxResidencies.length === 1}
                  >
                    Remove
                    <span className="visually-hidden"> tax residency {index + 1}</span>
                  </Button>
                </div>

                <div className={styles.grid}>
                  <Field
                    label="Country of tax residency"
                    required
                    error={visibleErrors[`tax.${index}.country`]}
                  >
                    {(props) => (
                      <select
                        {...props}
                        value={residency.country}
                        onChange={(event) =>
                          update({
                            taxResidencies: draft.taxResidencies.map((current, i) =>
                              i === index ? { ...current, country: event.target.value } : current,
                            ),
                          })
                        }
                      >
                        <option value="">Select a country</option>
                        {countries?.map((country) => (
                          <option key={country.code} value={country.code}>
                            {country.name}
                          </option>
                        ))}
                      </select>
                    )}
                  </Field>

                  <Field
                    label="Taxpayer identification number"
                    required
                    error={visibleErrors[`tax.${index}.tin`]}
                  >
                    {(props) => (
                      <input
                        {...props}
                        type="text"
                        value={residency.tin}
                        onChange={(event) =>
                          update({
                            taxResidencies: draft.taxResidencies.map((current, i) =>
                              i === index ? { ...current, tin: event.target.value } : current,
                            ),
                          })
                        }
                      />
                    )}
                  </Field>
                </div>

                <CheckboxField
                  label="Reportable under CRS"
                  checked={residency.crsReportable}
                  onChange={(crsReportable) =>
                    update({
                      taxResidencies: draft.taxResidencies.map((current, i) =>
                        i === index ? { ...current, crsReportable } : current,
                      ),
                    })
                  }
                />
                <CheckboxField
                  label="Reportable under FATCA"
                  checked={residency.fatcaReportable}
                  onChange={(fatcaReportable) =>
                    update({
                      taxResidencies: draft.taxResidencies.map((current, i) =>
                        i === index ? { ...current, fatcaReportable } : current,
                      ),
                    })
                  }
                />
              </div>
            ))}

            <div className={styles.rowActions}>
              <Button
                onClick={() =>
                  update({ taxResidencies: [...draft.taxResidencies, emptyResidency()] })
                }
              >
                Add tax residency
              </Button>
            </div>
          </fieldset>
        )}

        {step === 3 && (
          <div>
            <h2 className={styles.legend}>Review and submit</h2>
            <p className={styles.reviewNote}>
              Submitting scores the application and screens the entity together with every
              beneficial owner against the sanctions lists.
            </p>

            <dl className={styles.review}>
              <dt>Legal name</dt>
              <dd>{draft.legalName}</dd>
              <dt>Entity type</dt>
              <dd>{ENTITY_TYPES.find((type) => type.value === draft.entityType)?.label}</dd>
              <dt>Incorporation</dt>
              <dd>
                {countries?.find((c) => c.code === draft.countryOfIncorporation)?.name ??
                  draft.countryOfIncorporation}
              </dd>
              <dt>Operation</dt>
              <dd>
                {countries?.find((c) => c.code === draft.countryOfOperation)?.name ??
                  draft.countryOfOperation}
              </dd>
              <dt>Industry</dt>
              <dd>
                {industries?.find((i) => i.code === draft.industryCode)?.description ??
                  draft.industryCode}
              </dd>
              <dt>Annual turnover</dt>
              <dd>{money.format(Number(draft.annualTurnoverUsd || 0))}</dd>
              <dt>Expected monthly volume</dt>
              <dd>{money.format(Number(draft.expectedMonthlyVolumeUsd || 0))}</dd>
              <dt>Ownership layers</dt>
              <dd>{draft.ownershipLayers}</dd>
              <dt>Applicant is a PEP</dt>
              <dd>{draft.pep ? 'Yes' : 'No'}</dd>
              <dt>Beneficial owners</dt>
              <dd>
                {draft.beneficialOwners.map((owner) => (
                  <span key={owner.key} className={styles.reviewLine}>
                    {owner.fullName} &mdash; {owner.ownershipPercentage}%
                    {owner.pep ? ' (PEP)' : ''}
                  </span>
                ))}
              </dd>
              <dt>Tax residencies</dt>
              <dd>
                {draft.taxResidencies.map((residency) => (
                  <span key={residency.key} className={styles.reviewLine}>
                    {residency.country} &mdash; {residency.tin}
                    {residency.crsReportable ? ' (CRS)' : ''}
                    {residency.fatcaReportable ? ' (FATCA)' : ''}
                  </span>
                ))}
              </dd>
            </dl>

            {showErrors && Object.keys(errors).length > 0 && (
              <WarningAlert>
                Some details are still incomplete. Go back and correct the highlighted fields.
              </WarningAlert>
            )}
          </div>
        )}
      </div>

      <div className={styles.actions}>
        <Button onClick={goBack} disabled={step === 0}>
          Back
        </Button>
        {step < STEPS.length - 1 ? (
          <Button variant="primary" onClick={goNext}>
            Continue
          </Button>
        ) : (
          <Button variant="primary" onClick={submit} busy={creating || submitting}>
            {creating || submitting ? 'Submitting' : 'Submit for approval'}
          </Button>
        )}
      </div>
    </section>
  );
}
