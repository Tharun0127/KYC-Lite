import { HttpResponse, http } from 'msw';
import type {
  ApplicationDetail,
  ApplicationSummary,
  AuditEventView,
  CountryReference,
  IndustryReference,
  PageResponse,
  ScreeningHit,
} from '@domain/domain';

/**
 * The default MSW handlers: a small, coherent world the tests can reason about.
 *
 * Individual tests override a single route with `server.use(...)` rather than rebuilding
 * the whole fixture set, so each test states only the thing it is actually about.
 */

export const COUNTRIES: CountryReference[] = [
  { code: 'GB', name: 'United Kingdom', riskScore: 1, fatfStatus: 'NONE' },
  { code: 'CY', name: 'Cyprus', riskScore: 2, fatfStatus: 'NONE' },
  { code: 'RU', name: 'Russian Federation', riskScore: 4, fatfStatus: 'NONE' },
  { code: 'IR', name: 'Iran, Islamic Republic of', riskScore: 5, fatfStatus: 'BLACK_LIST' },
];

export const INDUSTRIES: IndustryReference[] = [
  { code: 'SOFTWARE', description: 'Software and IT services', riskScore: 2 },
  { code: 'LOGISTICS', description: 'Freight forwarding and logistics', riskScore: 3 },
  { code: 'CRYPTO_VASP', description: 'Virtual asset service provider', riskScore: 5 },
];

export const LOW_RISK_SUMMARY: ApplicationSummary = {
  id: '11111111-1111-1111-1111-111111111111',
  legalName: 'Kestrel Software Studio Limited',
  entityType: 'PRIVATE_LIMITED',
  countryOfIncorporation: 'GB',
  industryCode: 'SOFTWARE',
  status: 'DRAFT',
  riskScore: 24,
  riskRating: 'LOW',
  makerId: 'alice.maker',
  checkerId: null,
  pendingHits: 0,
  createdAt: '2026-08-01T09:00:00Z',
  updatedAt: '2026-08-01T09:05:00Z',
  version: 1,
};

export const HIGH_RISK_SUMMARY: ApplicationSummary = {
  id: '22222222-2222-2222-2222-222222222222',
  legalName: 'Orion Maritime Logistics Ltd',
  entityType: 'PRIVATE_LIMITED',
  countryOfIncorporation: 'CY',
  industryCode: 'LOGISTICS',
  status: 'PENDING_APPROVAL',
  riskScore: 78,
  riskRating: 'HIGH',
  makerId: 'alice.maker',
  checkerId: null,
  pendingHits: 1,
  createdAt: '2026-08-02T09:00:00Z',
  updatedAt: '2026-08-02T10:00:00Z',
  version: 3,
};

export const PENDING_HIT: ScreeningHit = {
  id: 'hit-1',
  watchlistEntryId: 'entry-1',
  sourceUid: '900001',
  subjectName: 'Orion Maritime Logistics Ltd',
  subjectType: 'ENTITY',
  matchedName: 'Orion Maritime Logistics Limited',
  matchScore: 97,
  listSource: 'OFAC_SDN',
  programs: ['RUSSIA-EO14024'],
  disposition: 'PENDING',
  dispositionedBy: null,
  dispositionComment: null,
  dispositionedAt: null,
};

export function detailFor(
  summary: ApplicationSummary,
  overrides: Partial<ApplicationDetail> = {},
): ApplicationDetail {
  return {
    id: summary.id,
    legalName: summary.legalName,
    entityType: summary.entityType,
    countryOfIncorporation: summary.countryOfIncorporation,
    countryOfOperation: summary.countryOfIncorporation,
    industryCode: summary.industryCode,
    annualTurnoverUsd: 450000,
    expectedMonthlyVolumeUsd: 40000,
    pep: false,
    ownershipLayers: 1,
    status: summary.status,
    riskScore: summary.riskScore,
    riskRating: summary.riskRating,
    makerId: summary.makerId,
    checkerId: summary.checkerId,
    createdAt: summary.createdAt,
    updatedAt: summary.updatedAt,
    version: summary.version,
    beneficialOwners: [
      {
        id: 'ubo-1',
        fullName: 'Jane Marie Fletcher',
        dateOfBirth: '1978-04-17',
        nationality: 'GB',
        ownershipPercentage: 60,
        pep: false,
        controllingStake: true,
      },
    ],
    taxResidencies: [
      {
        id: 'tax-1',
        country: 'GB',
        tin: 'GB1234567',
        crsReportable: true,
        fatcaReportable: false,
      },
    ],
    riskAssessment: {
      score: summary.riskScore,
      rating: summary.riskRating,
      sanctionsOverride: false,
      factors: [
        {
          code: 'COUNTRY_RISK',
          label: 'Country risk',
          weight: 30,
          points: 6,
          rationale: 'Highest jurisdiction score is 1 of 5, driven by GB',
        },
        {
          code: 'ENTITY_STRUCTURE',
          label: 'Entity structure',
          weight: 15,
          points: 6,
          rationale: 'PRIVATE_LIMITED carries a structural opacity score of 2 of 5',
        },
        {
          code: 'INDUSTRY_RISK',
          label: 'Industry risk',
          weight: 20,
          points: 8,
          rationale: 'Sector SOFTWARE scores 2 of 5',
        },
        {
          code: 'OWNERSHIP_OPACITY',
          label: 'Ownership opacity',
          weight: 15,
          points: 2,
          rationale: '1 ownership layer(s) with an identified controlling owner',
        },
        {
          code: 'PEP_EXPOSURE',
          label: 'PEP exposure',
          weight: 10,
          points: 0,
          rationale: 'No politically exposed person identified',
        },
        {
          code: 'TRANSACTION_PROFILE',
          label: 'Transaction profile',
          weight: 10,
          points: 2,
          rationale: 'Expected monthly volume falls in the under USD 100k band',
        },
      ],
    },
    screeningResults: [],
    ...overrides,
  };
}

/** A case file carrying one screening run with the given hits. */
export function detailWithHits(
  summary: ApplicationSummary,
  hits: ScreeningHit[],
): ApplicationDetail {
  return detailFor(summary, {
    screeningResults: [
      {
        id: 'result-1',
        subjectName: summary.legalName,
        subjectType: 'ENTITY',
        overallDecision: hits.some((hit) => hit.matchScore >= 95)
          ? 'CONFIRMED_MATCH'
          : 'POTENTIAL_MATCH',
        screenedAt: '2026-08-02T09:30:00Z',
        hits,
      },
    ],
  });
}

export const AUDIT_EVENTS: AuditEventView[] = [
  {
    id: 'audit-1',
    eventType: 'APPLICATION_CREATED',
    fromStatus: null,
    toStatus: 'DRAFT',
    actorId: 'alice.maker',
    actorRole: 'MAKER',
    payloadJson: '{"legalName":"Kestrel Software Studio Limited"}',
    occurredAt: '2026-08-01T09:00:00Z',
  },
  {
    id: 'audit-2',
    eventType: 'APPLICATION_SUBMITTED',
    fromStatus: 'DRAFT',
    toStatus: 'PENDING_APPROVAL',
    actorId: 'alice.maker',
    actorRole: 'MAKER',
    payloadJson: null,
    occurredAt: '2026-08-01T09:05:00Z',
  },
];

export function page<T>(content: T[]): PageResponse<T> {
  return {
    content,
    page: 0,
    size: 20,
    totalElements: content.length,
    totalPages: content.length === 0 ? 0 : 1,
    first: true,
    last: true,
  };
}

export const handlers = [
  http.post('/api/v1/auth/login', async ({ request }) => {
    const body = (await request.json()) as { username: string; role: string };
    return HttpResponse.json({
      token: 'test-token',
      username: body.username,
      role: body.role,
      expiresAt: '2030-01-01T00:00:00Z',
    });
  }),

  http.get('/api/v1/reference/countries', () => HttpResponse.json(COUNTRIES)),
  http.get('/api/v1/reference/industries', () => HttpResponse.json(INDUSTRIES)),

  http.get('/api/v1/applications', () =>
    HttpResponse.json(page([LOW_RISK_SUMMARY, HIGH_RISK_SUMMARY])),
  ),

  http.get('/api/v1/applications/:id', ({ params }) =>
    HttpResponse.json(
      params.id === HIGH_RISK_SUMMARY.id
        ? detailFor(HIGH_RISK_SUMMARY)
        : detailFor(LOW_RISK_SUMMARY),
    ),
  ),

  http.get('/api/v1/applications/:id/audit', () => HttpResponse.json(page(AUDIT_EVENTS))),
];
