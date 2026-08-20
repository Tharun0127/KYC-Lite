import { screen, waitFor } from '@testing-library/react';
import { HttpResponse, http } from 'msw';
import ApplicationDetailPage from '@features/applications/ApplicationDetailPage';
import { renderWithProviders } from '@test/renderWithProviders';
import { server } from '@test/server';
import { HIGH_RISK_SUMMARY, PENDING_HIT, detailWithHits, page } from '@test/handlers';
import { api } from './api';

/**
 * Cache invalidation.
 *
 * This is the behaviour most easily broken by a careless edit to the endpoint
 * definitions, and the one whose failure is hardest to spot by hand: a checker records a
 * verdict, the request succeeds, and the queue silently keeps showing the old risk badge.
 * The tests assert that the affected tags are actually refetched.
 */

const CASE_ID = HIGH_RISK_SUMMARY.id;

describe('tag invalidation', () => {
  it('refetches the case after a hit is dispositioned', async () => {
    let detailRequests = 0;
    server.use(
      http.get('/api/v1/applications/:id', () => {
        detailRequests += 1;
        return HttpResponse.json(
          detailRequests === 1
            ? detailWithHits(HIGH_RISK_SUMMARY, [PENDING_HIT])
            : detailWithHits(HIGH_RISK_SUMMARY, [
                {
                  ...PENDING_HIT,
                  disposition: 'FALSE_POSITIVE',
                  dispositionedBy: 'bob.checker',
                  dispositionComment: 'Different entity',
                },
              ]),
        );
      }),
      http.post('/api/v1/applications/:id/hits/:hitId/disposition', () =>
        HttpResponse.json(
          detailWithHits(HIGH_RISK_SUMMARY, [
            { ...PENDING_HIT, disposition: 'FALSE_POSITIVE', dispositionedBy: 'bob.checker' },
          ]),
        ),
      ),
    );

    const { user } = renderWithProviders(<ApplicationDetailPage />, {
      signedInAs: { username: 'bob.checker', role: 'CHECKER' },
      route: `/applications/${CASE_ID}`,
      path: '/applications/:id',
    });

    await screen.findByRole('button', { name: /record a verdict/i });
    expect(detailRequests).toBe(1);

    await user.click(screen.getByRole('button', { name: /record a verdict/i }));
    await user.click(screen.getByRole('radio', { name: /false positive/i }));
    await user.type(screen.getByRole('textbox', { name: /^rationale$/i }), 'Different entity');
    await user.click(screen.getByRole('button', { name: /save verdict/i }));

    // The mutation invalidates the Application tag, so the detail query runs again.
    await waitFor(() => expect(detailRequests).toBe(2));
    expect(await screen.findByText(/false positive by bob\.checker/i)).toBeInTheDocument();
  });

  it('refetches the queue after a decision, because the badge there is now stale', async () => {
    let listRequests = 0;
    server.use(
      http.get('/api/v1/applications', () => {
        listRequests += 1;
        return HttpResponse.json(page([HIGH_RISK_SUMMARY]));
      }),
      http.post('/api/v1/applications/:id/approve', () =>
        HttpResponse.json(detailWithHits({ ...HIGH_RISK_SUMMARY, status: 'APPROVED' }, [])),
      ),
    );

    const { store } = renderWithProviders(<div />, {
      signedInAs: { username: 'bob.checker', role: 'CHECKER' },
    });

    // Prime the queue, then decide the case and confirm the list is fetched again.
    store.dispatch(api.endpoints.listApplications.initiate({ page: 0, size: 20 }));
    await waitFor(() => expect(listRequests).toBe(1));

    await store.dispatch(
      api.endpoints.approveApplication.initiate({ id: CASE_ID, comment: 'Cleared' }),
    );

    await waitFor(() => expect(listRequests).toBe(2));
  });

  it('does not refetch reference data, which a migration owns and nothing invalidates', async () => {
    let countryRequests = 0;
    server.use(
      http.get('/api/v1/reference/countries', () => {
        countryRequests += 1;
        return HttpResponse.json([
          { code: 'GB', name: 'United Kingdom', riskScore: 1, fatfStatus: 'NONE' },
        ]);
      }),
      http.post('/api/v1/applications/:id/approve', () =>
        HttpResponse.json(detailWithHits({ ...HIGH_RISK_SUMMARY, status: 'APPROVED' }, [])),
      ),
    );

    const { store } = renderWithProviders(<div />, {
      signedInAs: { username: 'bob.checker', role: 'CHECKER' },
    });

    store.dispatch(api.endpoints.getCountries.initiate());
    await waitFor(() => expect(countryRequests).toBe(1));

    await store.dispatch(
      api.endpoints.approveApplication.initiate({ id: CASE_ID, comment: 'Cleared' }),
    );

    // A workflow action has no bearing on the country risk table.
    await new Promise((resolve) => setTimeout(resolve, 50));
    expect(countryRequests).toBe(1);
  });
});

describe('session handling', () => {
  it('clears the session when the server rejects the token', async () => {
    server.use(
      http.get('/api/v1/applications', () =>
        HttpResponse.json({ errorCode: 'UNAUTHENTICATED' }, { status: 401 }),
      ),
    );

    const { store } = renderWithProviders(<div />, {
      signedInAs: { username: 'bob.checker', role: 'CHECKER' },
    });
    expect(store.getState().auth.token).toBe('test-token');

    await store.dispatch(api.endpoints.listApplications.initiate({ page: 0, size: 20 }));

    await waitFor(() => {
      expect(store.getState().auth.token).toBeNull();
      expect(store.getState().auth.expired).toBe(true);
    });
  });

  it('sends the bearer token on every request', async () => {
    let authorization: string | null = null;
    server.use(
      http.get('/api/v1/applications', ({ request }) => {
        authorization = request.headers.get('Authorization');
        return HttpResponse.json(page([HIGH_RISK_SUMMARY]));
      }),
    );

    const { store } = renderWithProviders(<div />, {
      signedInAs: { username: 'bob.checker', role: 'CHECKER' },
    });

    await store.dispatch(api.endpoints.listApplications.initiate({ page: 0, size: 20 }));

    await waitFor(() => expect(authorization).toBe('Bearer test-token'));
  });
});
