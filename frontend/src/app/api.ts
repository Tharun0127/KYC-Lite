import { createApi, fetchBaseQuery } from '@reduxjs/toolkit/query/react';
import type { BaseQueryFn, FetchArgs, FetchBaseQueryError } from '@reduxjs/toolkit/query';
import type { RootState } from './store';
import type {
  ApplicationDetail,
  ApplicationPayload,
  ApplicationStatus,
  ApplicationSummary,
  AuditEventView,
  CountryReference,
  HitDisposition,
  IndustryReference,
  LoginRequest,
  PageResponse,
  RiskRating,
  TokenResponse,
} from '@domain/domain';

/**
 * The single RTK Query service.
 *
 * Every server call in the application goes through here. Components never call fetch,
 * so caching, invalidation, loading state and error shape are decided in one place
 * rather than re-implemented per screen.
 *
 * Tag invalidation is the part worth reading: a workflow action does not just update the
 * case it touched, it invalidates the queue as well, because approving a case removes it
 * from the checker's pending list and dispositioning a hit changes its risk badge there.
 */

/**
 * The API is always same-origin: NGINX serves the bundle and proxies /api/v1 to the two
 * services. The origin is stated explicitly rather than left as a bare relative path
 * because a relative URL has no meaning outside a document, and undici -- which backs
 * fetch under Jest -- rejects it outright.
 */
const API_BASE_URL =
  typeof window === 'undefined' ? '/api/v1' : `${window.location.origin}/api/v1`;

const baseQuery = fetchBaseQuery({
  baseUrl: API_BASE_URL,
  prepareHeaders: (headers, { getState }) => {
    const { token } = (getState() as RootState).auth;
    if (token) {
      headers.set('Authorization', `Bearer ${token}`);
    }
    return headers;
  },
});

/**
 * Wraps the base query so an expired or rejected token clears the session exactly once,
 * wherever it is noticed, instead of leaving every screen to handle its own 401.
 */
const baseQueryWithAuthGuard: BaseQueryFn<
  string | FetchArgs,
  unknown,
  FetchBaseQueryError
> = async (args, apiContext, extraOptions) => {
  const result = await baseQuery(args, apiContext, extraOptions);
  if (result.error?.status === 401) {
    const { sessionExpired } = await import('@features/auth/authSlice');
    apiContext.dispatch(sessionExpired());
  }
  return result;
};

export interface ApplicationQuery {
  status?: ApplicationStatus | '';
  riskRating?: RiskRating | '';
  q?: string;
  page?: number;
  size?: number;
}

export const api = createApi({
  reducerPath: 'api',
  baseQuery: baseQueryWithAuthGuard,
  tagTypes: ['Application', 'ApplicationList', 'Audit', 'Reference'],
  endpoints: (builder) => ({
    login: builder.mutation<TokenResponse, LoginRequest>({
      query: (body) => ({ url: '/auth/login', method: 'POST', body }),
    }),

    listApplications: builder.query<PageResponse<ApplicationSummary>, ApplicationQuery>({
      query: ({ status, riskRating, q, page = 0, size = 20 }) => {
        const params = new URLSearchParams();
        if (status) params.set('status', status);
        if (riskRating) params.set('riskRating', riskRating);
        if (q?.trim()) params.set('q', q.trim());
        params.set('page', String(page));
        params.set('size', String(size));
        return `/applications?${params.toString()}`;
      },
      providesTags: (result) =>
        result
          ? [
              ...result.content.map(({ id }) => ({ type: 'Application' as const, id })),
              { type: 'ApplicationList' as const, id: 'PARTIAL-LIST' },
            ]
          : [{ type: 'ApplicationList' as const, id: 'PARTIAL-LIST' }],
    }),

    getApplication: builder.query<ApplicationDetail, string>({
      query: (id) => `/applications/${id}`,
      providesTags: (_result, _error, id) => [{ type: 'Application', id }],
    }),

    createApplication: builder.mutation<ApplicationDetail, ApplicationPayload>({
      query: (body) => ({ url: '/applications', method: 'POST', body }),
      invalidatesTags: [{ type: 'ApplicationList', id: 'PARTIAL-LIST' }],
    }),

    updateApplication: builder.mutation<
      ApplicationDetail,
      { id: string; version: number } & ApplicationPayload
    >({
      query: ({ id, ...body }) => ({ url: `/applications/${id}`, method: 'PUT', body }),
      invalidatesTags: (_result, _error, { id }) => [
        { type: 'Application', id },
        { type: 'ApplicationList', id: 'PARTIAL-LIST' },
        { type: 'Audit', id },
      ],
    }),

    submitApplication: builder.mutation<ApplicationDetail, string>({
      query: (id) => ({ url: `/applications/${id}/submit`, method: 'POST' }),
      invalidatesTags: (_result, _error, id) => [
        { type: 'Application', id },
        { type: 'ApplicationList', id: 'PARTIAL-LIST' },
        { type: 'Audit', id },
      ],
    }),

    retryScreening: builder.mutation<ApplicationDetail, string>({
      query: (id) => ({ url: `/applications/${id}/retry-screening`, method: 'POST' }),
      invalidatesTags: (_result, _error, id) => [
        { type: 'Application', id },
        { type: 'ApplicationList', id: 'PARTIAL-LIST' },
        { type: 'Audit', id },
      ],
    }),

    approveApplication: builder.mutation<ApplicationDetail, { id: string; comment?: string }>({
      query: ({ id, comment }) => ({
        url: `/applications/${id}/approve`,
        method: 'POST',
        body: { comment: comment ?? '' },
      }),
      invalidatesTags: (_result, _error, { id }) => [
        { type: 'Application', id },
        { type: 'ApplicationList', id: 'PARTIAL-LIST' },
        { type: 'Audit', id },
      ],
    }),

    rejectApplication: builder.mutation<ApplicationDetail, { id: string; comment?: string }>({
      query: ({ id, comment }) => ({
        url: `/applications/${id}/reject`,
        method: 'POST',
        body: { comment: comment ?? '' },
      }),
      invalidatesTags: (_result, _error, { id }) => [
        { type: 'Application', id },
        { type: 'ApplicationList', id: 'PARTIAL-LIST' },
        { type: 'Audit', id },
      ],
    }),

    dispositionHit: builder.mutation<
      ApplicationDetail,
      { applicationId: string; hitId: string; disposition: HitDisposition; comment: string }
    >({
      query: ({ applicationId, hitId, disposition, comment }) => ({
        url: `/applications/${applicationId}/hits/${hitId}/disposition`,
        method: 'POST',
        body: { disposition, comment },
      }),
      // A verdict can flip the case to HIGH risk, so the queue badge is stale too.
      invalidatesTags: (_result, _error, { applicationId }) => [
        { type: 'Application', id: applicationId },
        { type: 'ApplicationList', id: 'PARTIAL-LIST' },
        { type: 'Audit', id: applicationId },
      ],
    }),

    getAuditTrail: builder.query<
      PageResponse<AuditEventView>,
      { id: string; page?: number; size?: number }
    >({
      query: ({ id, page = 0, size = 50 }) =>
        `/applications/${id}/audit?page=${page}&size=${size}`,
      providesTags: (_result, _error, { id }) => [{ type: 'Audit', id }],
    }),

    getCountries: builder.query<CountryReference[], void>({
      query: () => '/reference/countries',
      // Reference data is seeded by a migration and never changes at runtime.
      providesTags: [{ type: 'Reference', id: 'COUNTRIES' }],
      keepUnusedDataFor: 3600,
    }),

    getIndustries: builder.query<IndustryReference[], void>({
      query: () => '/reference/industries',
      providesTags: [{ type: 'Reference', id: 'INDUSTRIES' }],
      keepUnusedDataFor: 3600,
    }),
  }),
});

export const {
  useLoginMutation,
  useListApplicationsQuery,
  useGetApplicationQuery,
  useCreateApplicationMutation,
  useUpdateApplicationMutation,
  useSubmitApplicationMutation,
  useRetryScreeningMutation,
  useApproveApplicationMutation,
  useRejectApplicationMutation,
  useDispositionHitMutation,
  useGetAuditTrailQuery,
  useGetCountriesQuery,
  useGetIndustriesQuery,
} = api;
