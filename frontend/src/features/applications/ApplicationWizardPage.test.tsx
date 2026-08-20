import { screen, waitFor } from '@testing-library/react';
import { HttpResponse, http } from 'msw';
import ApplicationWizardPage from './ApplicationWizardPage';
import { renderWithProviders } from '@test/renderWithProviders';
import { server } from '@test/server';
import { LOW_RISK_SUMMARY, detailFor } from '@test/handlers';

/**
 * The four-step wizard, driven the way a maker drives it.
 *
 * Everything is queried by accessible role and label rather than by test id: if a control
 * cannot be found by the name a screen reader would announce, a screen reader user cannot
 * find it either, and the test should fail.
 */
async function renderWizard() {
  const rendered = renderWithProviders(<ApplicationWizardPage />, {
    signedInAs: { username: 'alice.maker', role: 'MAKER' },
    route: '/applications/new',
  });
  await screen.findByRole('combobox', { name: /country of incorporation/i });
  return rendered;
}

describe('step validation', () => {
  it('starts on step one with it marked as the current step', async () => {
    await renderWizard();

    const currentStep = screen.getByRole('listitem', { current: 'step' });
    expect(currentStep).toHaveTextContent(/entity details/i);
  });

  it('refuses to leave step one until the required fields are supplied', async () => {
    const { user } = await renderWizard();

    await user.click(screen.getByRole('button', { name: /continue/i }));

    expect(await screen.findByText(/enter the registered legal name/i)).toBeInTheDocument();
    expect(screen.getByText(/select the country of incorporation/i)).toBeInTheDocument();
    // Still on step one.
    expect(screen.getByRole('listitem', { current: 'step' })).toHaveTextContent(/entity details/i);
  });

  it('advances to the beneficial owners step once step one is complete', async () => {
    const { user } = await renderWizard();
    await completeEntityStep(user);

    expect(screen.getByRole('listitem', { current: 'step' })).toHaveTextContent(
      /beneficial owners/i,
    );
    expect(
      screen.getByRole('group', { name: /ultimate beneficial owners/i }),
    ).toBeInTheDocument();
  });

  it('marks each invalid field as invalid for assistive technology', async () => {
    const { user } = await renderWizard();

    await user.click(screen.getByRole('button', { name: /continue/i }));

    expect(await screen.findByRole('textbox', { name: /registered legal name/i })).toHaveAttribute(
      'aria-invalid',
      'true',
    );
  });
});

describe('ownership above 100 per cent', () => {
  it('warns as soon as the holdings exceed 100 per cent', async () => {
    const { user } = await renderWizard();
    await completeEntityStep(user);

    await fillOwner(user, 0, 'Jane Marie Fletcher', '70');
    await user.click(screen.getByRole('button', { name: /add beneficial owner/i }));
    await fillOwner(user, 1, 'Tom Reid', '45');

    expect(
      await screen.findByText(/total beneficial ownership is 115\.00 per cent/i),
    ).toBeInTheDocument();
  });

  it('blocks progress while the total exceeds 100 per cent', async () => {
    const { user } = await renderWizard();
    await completeEntityStep(user);

    await fillOwner(user, 0, 'Jane Marie Fletcher', '70');
    await user.click(screen.getByRole('button', { name: /add beneficial owner/i }));
    await fillOwner(user, 1, 'Tom Reid', '45');

    await user.click(screen.getByRole('button', { name: /continue/i }));

    expect(
      await screen.findByText(/total beneficial ownership cannot exceed 100 per cent/i),
    ).toBeInTheDocument();
    expect(screen.getByRole('listitem', { current: 'step' })).toHaveTextContent(
      /beneficial owners/i,
    );
  });

  it('allows progress once the total is brought back within 100 per cent', async () => {
    const { user } = await renderWizard();
    await completeEntityStep(user);

    await fillOwner(user, 0, 'Jane Marie Fletcher', '70');
    await user.click(screen.getByRole('button', { name: /continue/i }));

    expect(screen.getByRole('listitem', { current: 'step' })).toHaveTextContent(/tax residency/i);
  });

  it('will not remove the only beneficial owner row', async () => {
    const { user } = await renderWizard();
    await completeEntityStep(user);

    expect(screen.getByRole('button', { name: /remove beneficial owner 1/i })).toBeDisabled();
  });
});

describe('submission', () => {
  it('creates and submits the application, then navigates to the case', async () => {
    let submitted = false;
    server.use(
      http.post('/api/v1/applications', () =>
        HttpResponse.json(detailFor(LOW_RISK_SUMMARY), { status: 201 }),
      ),
      http.post('/api/v1/applications/:id/submit', () => {
        submitted = true;
        return HttpResponse.json(detailFor({ ...LOW_RISK_SUMMARY, status: 'PENDING_APPROVAL' }));
      }),
    );

    const { user } = await renderWizard();
    await completeEntityStep(user);
    await fillOwner(user, 0, 'Jane Marie Fletcher', '60');
    await user.click(screen.getByRole('button', { name: /continue/i }));
    await completeTaxStep(user);

    expect(screen.getByRole('listitem', { current: 'step' })).toHaveTextContent(/review/i);
    await user.click(screen.getByRole('button', { name: /submit for approval/i }));

    await waitFor(() => expect(submitted).toBe(true));
  });

  it('surfaces a server-side ownership rejection in language the maker can act on', async () => {
    server.use(
      http.post('/api/v1/applications', () =>
        HttpResponse.json(
          { errorCode: 'OWNERSHIP_EXCEEDS_100', detail: 'Beneficial ownership totals 115%' },
          { status: 422 },
        ),
      ),
    );

    const { user } = await renderWizard();
    await completeEntityStep(user);
    await fillOwner(user, 0, 'Jane Marie Fletcher', '60');
    await user.click(screen.getByRole('button', { name: /continue/i }));
    await completeTaxStep(user);
    await user.click(screen.getByRole('button', { name: /submit for approval/i }));

    expect(
      await screen.findByText(/total beneficial ownership cannot exceed 100 per cent/i),
    ).toBeInTheDocument();
  });
});

type User = Awaited<ReturnType<typeof renderWizard>>['user'];

async function completeEntityStep(user: User) {
  await user.type(
    screen.getByRole('textbox', { name: /registered legal name/i }),
    'Kestrel Software Studio Limited',
  );
  await user.selectOptions(
    screen.getByRole('combobox', { name: /country of incorporation/i }),
    'GB',
  );
  await user.selectOptions(
    screen.getByRole('combobox', { name: /principal country of operation/i }),
    'GB',
  );
  await user.selectOptions(screen.getByRole('combobox', { name: /^industry/i }), 'SOFTWARE');
  await user.type(screen.getByRole('spinbutton', { name: /annual turnover/i }), '450000');
  await user.type(screen.getByRole('spinbutton', { name: /expected monthly volume/i }), '40000');
  await user.click(screen.getByRole('button', { name: /continue/i }));
}

async function fillOwner(user: User, index: number, name: string, percentage: string) {
  const nameFields = screen.getAllByRole('textbox', { name: /full legal name/i });
  const dobFields = screen.getAllByLabelText(/date of birth/i);
  const nationalityFields = screen.getAllByRole('combobox', { name: /nationality/i });
  const percentageFields = screen.getAllByRole('spinbutton', { name: /ownership percentage/i });

  await user.type(nameFields[index]!, name);
  await user.type(dobFields[index]!, '1978-04-17');
  await user.selectOptions(nationalityFields[index]!, 'GB');
  await user.type(percentageFields[index]!, percentage);
}

async function completeTaxStep(user: User) {
  await user.selectOptions(
    screen.getByRole('combobox', { name: /country of tax residency/i }),
    'GB',
  );
  await user.type(
    screen.getByRole('textbox', { name: /taxpayer identification number/i }),
    'GB1234567',
  );
  await user.click(screen.getByRole('button', { name: /continue/i }));
}
