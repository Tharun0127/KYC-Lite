import {
  emptyDraft,
  emptyOwner,
  toPayload,
  totalOwnership,
  validateEntityStep,
  validateOwnersStep,
  validateStep,
  validateTaxStep,
} from './wizardModel';
import type { WizardDraft } from './wizardModel';

/**
 * The wizard's step rules, tested without rendering anything.
 *
 * These are the rules the step components enforce; keeping them in a plain module means
 * a boundary case can be pinned in three lines instead of by driving four screens.
 */

function completeDraft(): WizardDraft {
  return {
    ...emptyDraft(),
    legalName: 'Kestrel Software Studio Limited',
    countryOfIncorporation: 'GB',
    countryOfOperation: 'GB',
    industryCode: 'SOFTWARE',
    annualTurnoverUsd: '450000',
    expectedMonthlyVolumeUsd: '40000',
    ownershipLayers: '1',
    beneficialOwners: [
      {
        ...emptyOwner(),
        fullName: 'Jane Marie Fletcher',
        dateOfBirth: '1978-04-17',
        nationality: 'GB',
        ownershipPercentage: '60',
      },
    ],
    taxResidencies: [
      { key: 'tax-a', country: 'GB', tin: 'GB1234567', crsReportable: true, fatcaReportable: false },
    ],
  };
}

describe('entity step', () => {
  it('accepts a complete entity', () => {
    expect(validateEntityStep(completeDraft())).toEqual({});
  });

  it('requires the fields the server also requires', () => {
    const errors = validateEntityStep(emptyDraft());

    expect(Object.keys(errors)).toEqual(
      expect.arrayContaining([
        'legalName',
        'countryOfIncorporation',
        'countryOfOperation',
        'industryCode',
        'annualTurnoverUsd',
        'expectedMonthlyVolumeUsd',
      ]),
    );
  });

  it('rejects ownership layers outside 1 to 20', () => {
    expect(validateEntityStep({ ...completeDraft(), ownershipLayers: '0' })).toHaveProperty(
      'ownershipLayers',
    );
    expect(validateEntityStep({ ...completeDraft(), ownershipLayers: '21' })).toHaveProperty(
      'ownershipLayers',
    );
    expect(validateEntityStep({ ...completeDraft(), ownershipLayers: '20' })).not.toHaveProperty(
      'ownershipLayers',
    );
  });

  it('accepts a zero turnover but not a blank one', () => {
    expect(validateEntityStep({ ...completeDraft(), annualTurnoverUsd: '0' })).toEqual({});
    expect(validateEntityStep({ ...completeDraft(), annualTurnoverUsd: '' })).toHaveProperty(
      'annualTurnoverUsd',
    );
  });
});

describe('beneficial owners step', () => {
  it('accepts a single controlling owner', () => {
    expect(validateOwnersStep(completeDraft())).toEqual({});
  });

  it('sums the holdings, ignoring blanks', () => {
    const draft = completeDraft();
    draft.beneficialOwners = [
      { ...emptyOwner(), ownershipPercentage: '40' },
      { ...emptyOwner(), ownershipPercentage: '35.5' },
      { ...emptyOwner(), ownershipPercentage: '' },
    ];

    expect(totalOwnership(draft.beneficialOwners)).toBeCloseTo(75.5);
  });

  it('rejects a total above 100 per cent', () => {
    const draft = completeDraft();
    draft.beneficialOwners = [
      { ...emptyOwner(), fullName: 'A', dateOfBirth: '1980-01-01', nationality: 'GB', ownershipPercentage: '70' },
      { ...emptyOwner(), fullName: 'B', dateOfBirth: '1980-01-01', nationality: 'GB', ownershipPercentage: '45' },
    ];

    expect(validateOwnersStep(draft)).toHaveProperty(
      'totalOwnership',
      'Total beneficial ownership cannot exceed 100 per cent',
    );
  });

  it('accepts a total of exactly 100 per cent', () => {
    const draft = completeDraft();
    draft.beneficialOwners = [
      { ...emptyOwner(), fullName: 'A', dateOfBirth: '1980-01-01', nationality: 'GB', ownershipPercentage: '60' },
      { ...emptyOwner(), fullName: 'B', dateOfBirth: '1980-01-01', nationality: 'GB', ownershipPercentage: '40' },
    ];

    expect(validateOwnersStep(draft)).toEqual({});
  });

  it('rejects a date of birth in the future', () => {
    const draft = completeDraft();
    draft.beneficialOwners[0]!.dateOfBirth = '2999-01-01';

    expect(validateOwnersStep(draft)).toHaveProperty(['owner.0.dateOfBirth']);
  });

  it('rejects a zero or negative holding', () => {
    const draft = completeDraft();
    draft.beneficialOwners[0]!.ownershipPercentage = '0';

    expect(validateOwnersStep(draft)).toHaveProperty(['owner.0.ownershipPercentage']);
  });
});

describe('tax residency step', () => {
  it('accepts one jurisdiction with a TIN', () => {
    expect(validateTaxStep(completeDraft())).toEqual({});
  });

  it('rejects a duplicated jurisdiction', () => {
    const draft = completeDraft();
    draft.taxResidencies = [
      { key: 'a', country: 'GB', tin: 'GB1', crsReportable: false, fatcaReportable: false },
      { key: 'b', country: 'GB', tin: 'GB2', crsReportable: false, fatcaReportable: false },
    ];

    expect(validateTaxStep(draft)).toHaveProperty(['tax.1.country'], 'This jurisdiction is already listed');
  });

  it('requires a TIN', () => {
    const draft = completeDraft();
    draft.taxResidencies[0]!.tin = '   ';

    expect(validateTaxStep(draft)).toHaveProperty(['tax.0.tin']);
  });
});

describe('review step', () => {
  it('re-checks every earlier step', () => {
    const draft = completeDraft();
    draft.legalName = '';
    draft.taxResidencies[0]!.tin = '';

    const errors = validateStep(3, draft);

    expect(errors).toHaveProperty('legalName');
    expect(errors).toHaveProperty(['tax.0.tin']);
  });
});

describe('payload conversion', () => {
  it('converts the string draft into the numeric API payload', () => {
    const payload = toPayload(completeDraft());

    expect(payload).toMatchObject({
      legalName: 'Kestrel Software Studio Limited',
      entityType: 'PRIVATE_LIMITED',
      annualTurnoverUsd: 450000,
      expectedMonthlyVolumeUsd: 40000,
      ownershipLayers: 1,
    });
    expect(payload.beneficialOwners[0]).toMatchObject({
      fullName: 'Jane Marie Fletcher',
      ownershipPercentage: 60,
    });
    expect(payload.taxResidencies[0]).toMatchObject({ country: 'GB', tin: 'GB1234567' });
  });

  it('trims whitespace the user did not mean to send', () => {
    const draft = completeDraft();
    draft.legalName = '  Kestrel Software Studio Limited  ';
    draft.taxResidencies[0]!.tin = ' GB1234567 ';

    const payload = toPayload(draft);

    expect(payload.legalName).toBe('Kestrel Software Studio Limited');
    expect(payload.taxResidencies[0]!.tin).toBe('GB1234567');
  });
});
