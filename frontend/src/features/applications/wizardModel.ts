import type {
  ApplicationPayload,
  EntityType,
  TaxResidencyPayload,
  UboPayload,
} from '@domain/domain';

/**
 * The wizard's working draft and the rules that decide whether a step may be left.
 *
 * Validation lives here rather than in the step components so it can be unit-tested
 * without rendering anything, and so the Review step can re-check every earlier step
 * before it lets a maker submit.
 */

export interface WizardDraft {
  legalName: string;
  entityType: EntityType;
  countryOfIncorporation: string;
  countryOfOperation: string;
  industryCode: string;
  annualTurnoverUsd: string;
  expectedMonthlyVolumeUsd: string;
  pep: boolean;
  ownershipLayers: string;
  beneficialOwners: UboDraft[];
  taxResidencies: TaxResidencyDraft[];
}

export interface UboDraft {
  key: string;
  fullName: string;
  dateOfBirth: string;
  nationality: string;
  ownershipPercentage: string;
  pep: boolean;
}

export interface TaxResidencyDraft {
  key: string;
  country: string;
  tin: string;
  crsReportable: boolean;
  fatcaReportable: boolean;
}

export type Errors = Record<string, string>;

export const STEPS = ['Entity details', 'Beneficial owners', 'Tax residency', 'Review'] as const;

let sequence = 0;
/** Stable React keys for rows that have no server id yet. */
export function nextKey(prefix: string): string {
  sequence += 1;
  return `${prefix}-${sequence}`;
}

export function emptyDraft(): WizardDraft {
  return {
    legalName: '',
    entityType: 'PRIVATE_LIMITED',
    countryOfIncorporation: '',
    countryOfOperation: '',
    industryCode: '',
    annualTurnoverUsd: '',
    expectedMonthlyVolumeUsd: '',
    pep: false,
    ownershipLayers: '1',
    beneficialOwners: [emptyOwner()],
    taxResidencies: [emptyResidency()],
  };
}

export function emptyOwner(): UboDraft {
  return {
    key: nextKey('ubo'),
    fullName: '',
    dateOfBirth: '',
    nationality: '',
    ownershipPercentage: '',
    pep: false,
  };
}

export function emptyResidency(): TaxResidencyDraft {
  return {
    key: nextKey('tax'),
    country: '',
    tin: '',
    crsReportable: false,
    fatcaReportable: false,
  };
}

function isPositiveNumber(value: string): boolean {
  const parsed = Number(value);
  return value.trim() !== '' && Number.isFinite(parsed) && parsed >= 0;
}

/** Step 1: the entity itself. */
export function validateEntityStep(draft: WizardDraft): Errors {
  const errors: Errors = {};
  if (!draft.legalName.trim()) {
    errors.legalName = 'Enter the registered legal name';
  }
  if (!draft.countryOfIncorporation) {
    errors.countryOfIncorporation = 'Select the country of incorporation';
  }
  if (!draft.countryOfOperation) {
    errors.countryOfOperation = 'Select the principal country of operation';
  }
  if (!draft.industryCode) {
    errors.industryCode = 'Select the industry';
  }
  if (!isPositiveNumber(draft.annualTurnoverUsd)) {
    errors.annualTurnoverUsd = 'Enter the annual turnover in USD';
  }
  if (!isPositiveNumber(draft.expectedMonthlyVolumeUsd)) {
    errors.expectedMonthlyVolumeUsd = 'Enter the expected monthly volume in USD';
  }
  const layers = Number(draft.ownershipLayers);
  if (!Number.isInteger(layers) || layers < 1 || layers > 20) {
    errors.ownershipLayers = 'Ownership layers must be a whole number between 1 and 20';
  }
  return errors;
}

export function totalOwnership(owners: UboDraft[]): number {
  return owners.reduce((total, owner) => {
    const parsed = Number(owner.ownershipPercentage);
    return total + (Number.isFinite(parsed) ? parsed : 0);
  }, 0);
}

/**
 * Step 2: beneficial owners.
 *
 * Total ownership over 100% is a hard stop, not a warning: the server rejects it with
 * 422, so letting the maker carry on to step three would only waste their time.
 */
export function validateOwnersStep(draft: WizardDraft): Errors {
  const errors: Errors = {};

  draft.beneficialOwners.forEach((owner, index) => {
    if (!owner.fullName.trim()) {
      errors[`owner.${index}.fullName`] = 'Enter the full legal name';
    }
    if (!owner.dateOfBirth) {
      errors[`owner.${index}.dateOfBirth`] = 'Enter the date of birth';
    } else if (new Date(owner.dateOfBirth) >= new Date()) {
      errors[`owner.${index}.dateOfBirth`] = 'The date of birth must be in the past';
    }
    if (!owner.nationality) {
      errors[`owner.${index}.nationality`] = 'Select the nationality';
    }
    const percentage = Number(owner.ownershipPercentage);
    if (!owner.ownershipPercentage.trim() || !Number.isFinite(percentage) || percentage <= 0) {
      errors[`owner.${index}.ownershipPercentage`] = 'Enter a holding greater than zero';
    } else if (percentage > 100) {
      errors[`owner.${index}.ownershipPercentage`] = 'A single holding cannot exceed 100 per cent';
    }
  });

  if (totalOwnership(draft.beneficialOwners) > 100) {
    errors.totalOwnership = 'Total beneficial ownership cannot exceed 100 per cent';
  }

  return errors;
}

/** Step 3: FATCA and CRS. */
export function validateTaxStep(draft: WizardDraft): Errors {
  const errors: Errors = {};
  const seen = new Set<string>();

  draft.taxResidencies.forEach((residency, index) => {
    if (!residency.country) {
      errors[`tax.${index}.country`] = 'Select the country of tax residency';
    } else if (seen.has(residency.country)) {
      errors[`tax.${index}.country`] = 'This jurisdiction is already listed';
    } else {
      seen.add(residency.country);
    }
    if (!residency.tin.trim()) {
      errors[`tax.${index}.tin`] = 'Enter the taxpayer identification number';
    }
  });

  return errors;
}

/** Every step, used by the Review step before it enables Submit. */
export function validateStep(step: number, draft: WizardDraft): Errors {
  switch (step) {
    case 0:
      return validateEntityStep(draft);
    case 1:
      return validateOwnersStep(draft);
    case 2:
      return validateTaxStep(draft);
    default:
      return {
        ...validateEntityStep(draft),
        ...validateOwnersStep(draft),
        ...validateTaxStep(draft),
      };
  }
}

/** Converts the string-typed draft into the numeric payload the API expects. */
export function toPayload(draft: WizardDraft): ApplicationPayload {
  const beneficialOwners: UboPayload[] = draft.beneficialOwners.map((owner) => ({
    fullName: owner.fullName.trim(),
    dateOfBirth: owner.dateOfBirth,
    nationality: owner.nationality,
    ownershipPercentage: Number(owner.ownershipPercentage),
    pep: owner.pep,
  }));

  const taxResidencies: TaxResidencyPayload[] = draft.taxResidencies.map((residency) => ({
    country: residency.country,
    tin: residency.tin.trim(),
    crsReportable: residency.crsReportable,
    fatcaReportable: residency.fatcaReportable,
  }));

  return {
    legalName: draft.legalName.trim(),
    entityType: draft.entityType,
    countryOfIncorporation: draft.countryOfIncorporation,
    countryOfOperation: draft.countryOfOperation,
    industryCode: draft.industryCode,
    annualTurnoverUsd: Number(draft.annualTurnoverUsd),
    expectedMonthlyVolumeUsd: Number(draft.expectedMonthlyVolumeUsd),
    pep: draft.pep,
    ownershipLayers: Number(draft.ownershipLayers),
    beneficialOwners,
    taxResidencies,
  };
}
