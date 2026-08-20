import { screen, waitFor, within } from '@testing-library/react';
import { HttpResponse, http } from 'msw';
import ApplicationsListPage from './ApplicationsListPage';
import { renderWithProviders } from '@test/renderWithProviders';
import { server } from '@test/server';
import { HIGH_RISK_SUMMARY, LOW_RISK_SUMMARY, page } from '@test/handlers';

function renderQueue(role: 'MAKER' | 'CHECKER' = 'CHECKER') {
  return renderWithProviders(<ApplicationsListPage />, {
    signedInAs: { username: role === 'MAKER' ? 'alice.maker' : 'bob.checker', role },
    route: '/applications',
  });
}

describe('the applications queue', () => {
  it('renders a real table with a caption and column headers', async () => {
    renderQueue();

    const table = await screen.findByRole('table', { name: /client applications/i });
    expect(within(table).getByRole('columnheader', { name: /legal name/i })).toBeInTheDocument();
    expect(within(table).getByRole('columnheader', { name: /risk/i })).toBeInTheDocument();
    expect(within(table).getAllByRole('row')).toHaveLength(3); // header plus two cases
  });

  it('states each risk rating in words as well as colour', async () => {
    renderQueue();

    await screen.findByRole('table');
    expect(screen.getByLabelText(/risk rating low, score 24 out of 100/i)).toBeInTheDocument();
    expect(screen.getByLabelText(/risk rating high, score 78 out of 100/i)).toBeInTheDocument();
  });

  it('shows the count of open hits so a checker can triage the queue', async () => {
    renderQueue();

    await screen.findByRole('table');
    const orionRow = screen.getByRole('row', { name: /orion maritime logistics/i });
    expect(within(orionRow).getByText('1')).toBeInTheDocument();
  });

  it('offers the new-application link to a maker and not to a checker', async () => {
    const { unmount } = renderQueue('MAKER');
    expect(await screen.findByRole('link', { name: /new application/i })).toBeInTheDocument();
    unmount();

    renderQueue('CHECKER');
    await screen.findByRole('table');
    expect(screen.queryByRole('link', { name: /new application/i })).not.toBeInTheDocument();
  });

  it('sends the chosen filters to the server', async () => {
    const requestedUrls: string[] = [];
    server.use(
      http.get('/api/v1/applications', ({ request }) => {
        requestedUrls.push(request.url);
        return HttpResponse.json(page([HIGH_RISK_SUMMARY]));
      }),
    );

    const { user } = renderQueue();
    await screen.findByRole('table');

    await user.selectOptions(screen.getByRole('combobox', { name: /^status$/i }), 'PENDING_APPROVAL');
    await waitFor(() =>
      expect(requestedUrls.some((url) => url.includes('status=PENDING_APPROVAL'))).toBe(true),
    );

    await user.selectOptions(screen.getByRole('combobox', { name: /risk rating/i }), 'HIGH');
    await waitFor(() =>
      expect(requestedUrls.some((url) => url.includes('riskRating=HIGH'))).toBe(true),
    );
  });

  it('explains an empty result rather than showing a blank table', async () => {
    server.use(http.get('/api/v1/applications', () => HttpResponse.json(page([]))));

    renderQueue();

    expect(await screen.findByText(/no applications yet/i)).toBeInTheDocument();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });

  it('distinguishes an empty filter result from an empty queue', async () => {
    const { user } = renderQueue();
    await screen.findByRole('table');

    server.use(http.get('/api/v1/applications', () => HttpResponse.json(page([]))));
    await user.selectOptions(screen.getByRole('combobox', { name: /^status$/i }), 'APPROVED');

    expect(await screen.findByText(/no applications match these filters/i)).toBeInTheDocument();
  });

  it('disables Clear filters until a filter is actually set', async () => {
    const { user } = renderQueue();
    await screen.findByRole('table');

    const clear = screen.getByRole('button', { name: /clear filters/i });
    expect(clear).toBeDisabled();

    await user.selectOptions(screen.getByRole('combobox', { name: /^status$/i }), 'DRAFT');
    expect(clear).toBeEnabled();
  });

  it('announces the page position through a live region', async () => {
    renderQueue();

    await screen.findByRole('table');
    const pagination = screen.getByRole('navigation', { name: /pagination/i });
    expect(within(pagination).getByText(/page 1 of 1/i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /previous/i })).toBeDisabled();
    expect(screen.getByRole('button', { name: /next/i })).toBeDisabled();
  });

  it('surfaces a failed load instead of an empty screen', async () => {
    server.use(
      http.get('/api/v1/applications', () =>
        HttpResponse.json({ errorCode: 'INTERNAL_ERROR' }, { status: 500 }),
      ),
    );

    renderQueue();

    expect(await screen.findByRole('alert')).toHaveTextContent(/unable to continue/i);
  });

  it('links each row through to its case file', async () => {
    renderQueue();

    const link = await screen.findByRole('link', { name: LOW_RISK_SUMMARY.legalName });
    expect(link).toHaveAttribute('href', `/applications/${LOW_RISK_SUMMARY.id}`);
  });
});
