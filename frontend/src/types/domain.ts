/**
 * The API contract, mirrored from the backend DTOs.
 *
 * Hand-written rather than generated from the OpenAPI document: the contract is small
 * and stable, and a generated client would obscure exactly the shapes a reviewer wants
 * to see. `npm run lint:types` fails the moment a component drifts from what the server
 * actually returns.
 */

export type Role = 'MAKER' | 'CHECKER';

export type ApplicationStatus =
  | 'DRAFT'
  | 'SUBMITTED'
  | 'SCREENING'
  | 'PENDING_APPROVAL'
  | 'APPROVED'
  | 'REJECTED';

export type EntityType =
  | 'SOLE_PROPRIETOR'
  | 'PRIVATE_LIMITED'
  | 'PUBLIC_LISTED'
  | 'PARTNERSHIP'
  | 'TRUST'
  | 'NGO';

export type RiskRating = 'LOW' | 'MEDIUM' | 'HIGH';

export type OverallDecision = 'CLEAR' | 'POTENTIAL_MATCH' | 'CONFIRMED_MATCH';

export type HitDisposition = 'PENDING' | 'TRUE_MATCH' | 'FALSE_POSITIVE';

export type ListSource = 'OFAC_SDN' | 'UN_CONSOLIDATED';

export type SubjectType = 'ENTITY' | 'INDIVIDUAL';

export type AuditEventType =
  | 'APPLICATION_CREATED'
  | 'APPLICATION_UPDATED'
  | 'APPLICATION_SUBMITTED'
  | 'SCREENING_COMPLETED'
  | 'SCREENING_DEFERRED'
  | 'RISK_ASSESSED'
  | 'HIT_DISPOSITIONED'
  | 'APPLICATION_APPROVED'
  | 'APPLICATION_REJECTED';

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface Ubo {
  id: string;
  fullName: string;
  dateOfBirth: string;
  nationality: string;
  ownershipPercentage: number;
  pep: boolean;
  controllingStake: boolean;
}

export interface TaxResidency {
  id: string;
  country: string;
  tin: string;
  crsReportable: boolean;
  fatcaReportable: boolean;
}

export interface RiskFactor {
  code: string;
  label: string;
  weight: number;
  points: number;
  rationale: string;
}

export interface RiskAssessment {
  score: number | null;
  rating: RiskRating | null;
  /** True when a confirmed sanctions match forced the rating to HIGH. */
  sanctionsOverride: boolean;
  factors: RiskFactor[];
}

export interface ScreeningHit {
  id: string;
  watchlistEntryId: string;
  sourceUid: string;
  subjectName: string;
  subjectType: SubjectType;
  matchedName: string;
  matchScore: number;
  listSource: ListSource;
  programs: string[];
  disposition: HitDisposition;
  dispositionedBy: string | null;
  dispositionComment: string | null;
  dispositionedAt: string | null;
}

export interface ScreeningResult {
  id: string;
  subjectName: string;
  subjectType: SubjectType;
  overallDecision: OverallDecision;
  screenedAt: string;
  hits: ScreeningHit[];
}

export interface ApplicationSummary {
  id: string;
  legalName: string;
  entityType: EntityType;
  countryOfIncorporation: string;
  industryCode: string;
  status: ApplicationStatus;
  riskScore: number | null;
  riskRating: RiskRating | null;
  makerId: string;
  checkerId: string | null;
  pendingHits: number;
  createdAt: string;
  updatedAt: string;
  version: number;
}

export interface ApplicationDetail {
  id: string;
  legalName: string;
  entityType: EntityType;
  countryOfIncorporation: string;
  countryOfOperation: string;
  industryCode: string;
  annualTurnoverUsd: number;
  expectedMonthlyVolumeUsd: number;
  pep: boolean;
  ownershipLayers: number;
  status: ApplicationStatus;
  riskScore: number | null;
  riskRating: RiskRating | null;
  makerId: string;
  checkerId: string | null;
  createdAt: string;
  updatedAt: string;
  version: number;
  beneficialOwners: Ubo[];
  taxResidencies: TaxResidency[];
  riskAssessment: RiskAssessment;
  screeningResults: ScreeningResult[];
}

export interface AuditEventView {
  id: string;
  eventType: AuditEventType;
  fromStatus: ApplicationStatus | null;
  toStatus: ApplicationStatus | null;
  actorId: string;
  actorRole: Role;
  payloadJson: string | null;
  occurredAt: string;
}

export interface CountryReference {
  code: string;
  name: string;
  riskScore: number;
  fatfStatus: 'NONE' | 'GREY_LIST' | 'BLACK_LIST';
}

export interface IndustryReference {
  code: string;
  description: string;
  riskScore: number;
}

/** Request payloads. */

export interface UboPayload {
  fullName: string;
  dateOfBirth: string;
  nationality: string;
  ownershipPercentage: number;
  pep: boolean;
}

export interface TaxResidencyPayload {
  country: string;
  tin: string;
  crsReportable: boolean;
  fatcaReportable: boolean;
}

export interface ApplicationPayload {
  legalName: string;
  entityType: EntityType;
  countryOfIncorporation: string;
  countryOfOperation: string;
  industryCode: string;
  annualTurnoverUsd: number;
  expectedMonthlyVolumeUsd: number;
  pep: boolean;
  ownershipLayers: number;
  beneficialOwners: UboPayload[];
  taxResidencies: TaxResidencyPayload[];
}

export interface LoginRequest {
  username: string;
  role: Role;
}

export interface TokenResponse {
  token: string;
  username: string;
  role: Role;
  expiresAt: string;
}

/**
 * RFC 7807 problem body.
 *
 * The UI branches on `errorCode`, never on the status: a sanctions block, a stale write
 * and an edit of a submitted case are all 409 and need three different messages.
 */
export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  errorCode?: string;
  path?: string;
  violations?: Array<{ field: string; message: string }>;
  [key: string]: unknown;
}
