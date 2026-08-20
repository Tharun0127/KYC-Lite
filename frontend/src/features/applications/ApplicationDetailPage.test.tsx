import { screen, waitFor, within } from '@testing-library/react';
import { HttpResponse, http } from 'msw';
import ApplicationDetailPage from './ApplicationDetailPage';
import { renderWithProviders } from '@test/renderWithProviders';
import { server } from '@test/server';
import { HIGH_RISK_SUMMARY, LOW_RISK_SUMMARY, PENDING_HIT, detailFor, detailWithHits } from '@test/handlers';
import type { ApplicationDetail } from '@domain/domain';

const CASE_ID = HIGH_RISK_SUMMARY.id;

function renderDetail(role: 'MAKER' | 'CHECKER', username = 'bob.checker') {
  return renderWithProviders(<ApplicationDetailPage />, {
    signedInAs: { username, role },
    route: `/applications/${CASE_ID}`,
    path: '/applications/:id',
  });
}

function stubDetail(detail: ApplicationDetail) {
  server.use(http.get('/api/v1/applications/:id', () => HttpResponse.json(detail)));
}

describe('maker and checker see different screens', () => {
  it('shows a maker the case data and the risk breakdown, but no decision controls', async () => {
    stubDetail(detailWithHits(HIGH_RISK_SUMMARY, [PENDING_HIT]));
    renderDetail('MAKER', 'alice.maker');

    expect(
      await screen.findByRole('heading', { name: /orion maritime logistics ltd/i }),
    ).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: /customer risk assessment/i })).toBeInTheDocument();

    expect(screen.queryByRole('heading', { name: /^decision$/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^approve$/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: /sanctions screening/i })).not.toBeInTheDocument();
  });

  it('shows a checker the hits panel and the decision controls', async () => {
    stubDetail(detailWithHits(HIGH_RISK_SUMMARY, [PENDING_HIT]));
    renderDetail('CHECKER');

    expect(
      await screen.findByRole('heading', { name: /sanctions screening/i }),
    ).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: /^decision$/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /^approve$/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /^reject$/i })).toBeInTheDocument();
  });
});

describe('approval gating', () => {
  it('disables approval while a hit is still awaiting a verdict, and says why', async () => {
    stubDetail(detailWithHits(HIGH_RISK_SUMMARY, [PENDING_HIT]));
    renderDetail('CHECKER');

    expect(await screen.findByRole('button', { name: /^approve$/i })).toBeDisabled();
    expect(
      screen.getByText(/1 screening hit is still awaiting a verdict/i),
    ).toBeInTheDocument();
  });

  it('disables approval on a confirmed sanctions match and explains the permanent block', async () => {
    stubDetail(
      detailWithHits(HIGH_RISK_SUMMARY, [
        {
          ...PENDING_HIT,
          disposition: 'TRUE_MATCH',
          dispositionedBy: 'bob.checker',
          dispositionComment: 'Confirmed against the SDN entry',
        },
      ]),
    );
    renderDetail('CHECKER');

    expect(await screen.findByRole('button', { name: /^approve$/i })).toBeDisabled();
    expect(
      screen.getByText(/a confirmed sanctions match permanently blocks approval/i),
    ).toBeInTheDocument();
    // Rejection stays available: declining a client is never blocked.
    expect(screen.getByRole('button', { name: /^reject$/i })).toBeEnabled();
  });

  it('blocks a checker from deciding a case they prepared themselves', async () => {
    stubDetail(detailFor({ ...HIGH_RISK_SUMMARY, makerId: 'bob.checker' }));
    renderDetail('CHECKER');

    expect(await screen.findByRole('button', { name: /^approve$/i })).toBeDisabled();
    expect(
      screen.getByText(/you prepared this application, so it needs a different checker/i),
    ).toBeInTheDocument();
  });

  it('enables approval once every hit is dispositioned as a false positive', async () => {
    stubDetail(
      detailWithHits(HIGH_RISK_SUMMARY, [
        {
          ...PENDING_HIT,
          disposition: 'FALSE_POSITIVE',
          dispositionedBy: 'bob.checker',
          dispositionComment: 'Different jurisdiction and date of birth',
        },
      ]),
    );
    renderDetail('CHECKER');

    expect(await screen.findByRole('button', { name: /^approve$/i })).toBeEnabled();
  });

  it('translates a server-side sanctions block into an actionable message', async () => {
    stubDetail(detailFor(HIGH_RISK_SUMMARY));
    server.use(
      http.post('/api/v1/applications/:id/approve', () =>
        HttpResponse.json({ errorCode: 'SANCTIONS_MATCH_BLOCK' }, { status: 409 }),
      ),
    );
    const { user } = renderDetail('CHECKER');

    await user.click(await screen.findByRole('button', { name: /^approve$/i }));

    expect(
      await screen.findByText(/carries a confirmed sanctions match and can no longer be approved/i),
    ).toBeInTheDocument();
  });
});

describe('hit disposition', () => {
  it('requires a verdict and a written rationale before it will save', async () => {
    stubDetail(detailWithHits(HIGH_RISK_SUMMARY, [PENDING_HIT]));
    const { user } = renderDetail('CHECKER');

    await user.click(await screen.findByRole('button', { name: /record a verdict/i }));

    const save = screen.getByRole('button', { name: /save verdict/i });
    expect(save).toBeDisabled();

    await user.click(screen.getByRole('radio', { name: /false positive/i }));
    expect(save).toBeDisabled();
    expect(
      screen.getByText(/a written rationale is required before a verdict can be recorded/i),
    ).toBeInTheDocument();

    await user.type(screen.getByRole('textbox', { name: /^rationale$/i }), 'Different entity');
    expect(save).toBeEnabled();
  });

  it('warns before a true match is recorded that it blocks approval permanently', async () => {
    stubDetail(detailWithHits(HIGH_RISK_SUMMARY, [PENDING_HIT]));
    const { user } = renderDetail('CHECKER');

    await user.click(await screen.findByRole('button', { name: /record a verdict/i }));
    await user.click(screen.getByRole('radio', { name: /true match/i }));

    expect(
      screen.getByText(/forces the application to high risk and permanently blocks approval/i),
    ).toBeInTheDocument();
  });

  it('sends the verdict and the rationale to the server', async () => {
    stubDetail(detailWithHits(HIGH_RISK_SUMMARY, [PENDING_HIT]));

    let received: unknown = null;
    server.use(
      http.post('/api/v1/applications/:id/hits/:hitId/disposition', async ({ request, params }) => {
        received = { hitId: params.hitId, body: await request.json() };
        return HttpResponse.json(
          detailWithHits(HIGH_RISK_SUMMARY, [
            { ...PENDING_HIT, disposition: 'FALSE_POSITIVE', dispositionedBy: 'bob.checker' },
          ]),
        );
      }),
    );

    const { user } = renderDetail('CHECKER');
    await user.click(await screen.findByRole('button', { name: /record a verdict/i }));
    await user.click(screen.getByRole('radio', { name: /false positive/i }));
    await user.type(
      screen.getByRole('textbox', { name: /^rationale$/i }),
      'Different jurisdiction and date of birth',
    );
    await user.click(screen.getByRole('button', { name: /save verdict/i }));

    await waitFor(() =>
      expect(received).toEqual({
        hitId: PENDING_HIT.id,
        body: {
          disposition: 'FALSE_POSITIVE',
          comment: 'Different jurisdiction and date of birth',
        },
      }),
    );
  });

  it('shows a recorded verdict with who took it and why, and offers no second one', async () => {
    stubDetail(
      detailWithHits(HIGH_RISK_SUMMARY, [
        {
          ...PENDING_HIT,
          disposition: 'TRUE_MATCH',
          dispositionedBy: 'bob.checker',
          dispositionComment: 'Confirmed against the SDN entry',
        },
      ]),
    );
    renderDetail('CHECKER');

    expect(
      await screen.findByText(/true match by bob\.checker/i),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /record a verdict/i })).not.toBeInTheDocument();
  });

  it('reports a clean screening rather than an empty panel', async () => {
    stubDetail(
      detailFor(HIGH_RISK_SUMMARY, {
        screeningResults: [
          {
            id: 'result-clear',
            subjectName: HIGH_RISK_SUMMARY.legalName,
            subjectType: 'ENTITY',
            overallDecision: 'CLEAR',
            screenedAt: '2026-08-02T09:30:00Z',
            hits: [],
          },
        ],
      }),
    );
    renderDetail('CHECKER');

    expect(await screen.findByText(/screening returned no matches/i)).toBeInTheDocument();
  });
});

describe('risk breakdown', () => {
  it('shows every weighted factor with its points and rationale', async () => {
    stubDetail(detailFor(LOW_RISK_SUMMARY));
    renderDetail('CHECKER');

    const risk = await screen.findByRole('heading', { name: /customer risk assessment/i });
    const card = risk.closest('article');
    expect(card).not.toBeNull();

    const meters = within(card as HTMLElement).getAllByRole('meter');
    expect(meters).toHaveLength(6);
    expect(
      within(card as HTMLElement).getByRole('meter', { name: /country risk: 6 of 30 points/i }),
    ).toBeInTheDocument();
    expect(
      within(card as HTMLElement).getByText(/highest jurisdiction score is 1 of 5/i),
    ).toBeInTheDocument();
  });

  it('flags a sanctions override as an override rather than a high score', async () => {
    stubDetail(
      detailFor(HIGH_RISK_SUMMARY, {
        riskAssessment: {
          ...detailFor(HIGH_RISK_SUMMARY).riskAssessment,
          sanctionsOverride: true,
          rating: 'HIGH',
        },
      }),
    );
    renderDetail('CHECKER');

    expect(
      await screen.findByText(/a confirmed sanctions match has forced this rating to high/i),
    ).toBeInTheDocument();
  });
});

describe('a case parked awaiting screening', () => {
  it('offers a retry rather than leaving the checker stuck', async () => {
    stubDetail(detailFor({ ...HIGH_RISK_SUMMARY, status: 'SCREENING' }));

    let retried = false;
    server.use(
      http.post('/api/v1/applications/:id/retry-screening', () => {
        retried = true;
        return HttpResponse.json(detailFor(HIGH_RISK_SUMMARY));
      }),
    );

    const { user } = renderDetail('CHECKER');

    expect(
      await screen.findByText(/parked awaiting a sanctions screening result/i),
    ).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /retry screening/i }));

    await waitFor(() => expect(retried).toBe(true));
  });
});
