import { screen } from '@testing-library/react';
import { HttpResponse, http } from 'msw';
import AuditTimelinePage from './AuditTimelinePage';
import { renderWithProviders } from '@test/renderWithProviders';
import { server } from '@test/server';
import { LOW_RISK_SUMMARY, page } from '@test/handlers';

function renderTimeline() {
  return renderWithProviders(<AuditTimelinePage />, {
    signedInAs: { username: 'bob.checker', role: 'CHECKER' },
    route: `/applications/${LOW_RISK_SUMMARY.id}/audit`,
    path: '/applications/:id/audit',
  });
}

describe('the audit timeline', () => {
  it('lists the events oldest first, as an ordered list', async () => {
    renderTimeline();

    const items = await screen.findAllByRole('listitem');
    expect(items).toHaveLength(2);
    expect(items[0]).toHaveTextContent(/application created/i);
    expect(items[1]).toHaveTextContent(/submitted for approval/i);
  });

  it('names the actor and their role on each event', async () => {
    renderTimeline();

    expect(await screen.findAllByText(/alice.maker · maker/i)).toHaveLength(2);
  });

  it('shows the status transition each event produced', async () => {
    renderTimeline();

    await screen.findAllByRole('listitem');
    expect(screen.getByText(/draft →/i)).toBeInTheDocument();
    expect(screen.getByText('PENDING_APPROVAL')).toBeInTheDocument();
  });

  it('offers the journalled payload without putting it in the way', async () => {
    const { user } = renderTimeline();

    const disclosure = await screen.findByText(/what was submitted/i);
    await user.click(disclosure);

    expect(screen.getByText(/kestrel software studio limited/i)).toBeInTheDocument();
  });

  it('states that the records cannot be altered', async () => {
    renderTimeline();

    expect(
      await screen.findByText(/append-only and cannot be altered/i),
    ).toBeInTheDocument();
  });

  it('explains an empty trail rather than showing nothing', async () => {
    server.use(http.get('/api/v1/applications/:id/audit', () => HttpResponse.json(page([]))));

    renderTimeline();

    expect(
      await screen.findByText(/no audit events have been recorded/i),
    ).toBeInTheDocument();
  });
});
