import { screen, waitFor } from '@testing-library/react';
import { HttpResponse, http } from 'msw';
import LoginPage from './LoginPage';
import { renderWithProviders } from '@test/renderWithProviders';
import { server } from '@test/server';

describe('sign-in', () => {
  it('will not submit without a username', async () => {
    const { user, store } = renderWithProviders(<LoginPage />, { route: '/login' });

    await user.click(screen.getByRole('button', { name: /sign in/i }));

    expect(
      await screen.findByText(/enter the username you are acting as/i),
    ).toBeInTheDocument();
    expect(store.getState().auth.token).toBeNull();
  });

  it('signs in with the chosen role and stores the session', async () => {
    const { user, store } = renderWithProviders(<LoginPage />, { route: '/login' });

    await user.type(screen.getByRole('textbox', { name: /username/i }), 'bob.checker');
    await user.click(screen.getByRole('radio', { name: /checker/i }));
    await user.click(screen.getByRole('button', { name: /sign in/i }));

    await waitFor(() => {
      expect(store.getState().auth.token).toBe('test-token');
      expect(store.getState().auth.role).toBe('CHECKER');
      expect(store.getState().auth.username).toBe('bob.checker');
    });
  });

  it('defaults to the maker role', async () => {
    renderWithProviders(<LoginPage />, { route: '/login' });

    expect(screen.getByRole('radio', { name: /maker/i })).toBeChecked();
    expect(screen.getByRole('radio', { name: /checker/i })).not.toBeChecked();
  });

  it('says plainly that no password is checked', () => {
    renderWithProviders(<LoginPage />, { route: '/login' });

    expect(screen.getByText(/no password is checked/i)).toBeInTheDocument();
  });

  it('explains an expired session rather than silently returning to login', () => {
    renderWithProviders(<LoginPage />, {
      route: '/login',
      preloadedState: {
        auth: { token: null, username: null, role: null, expiresAt: null, expired: true },
      },
    });

    expect(screen.getByRole('alert')).toHaveTextContent(/your session has ended/i);
  });

  it('surfaces a failed sign-in', async () => {
    server.use(
      http.post('/api/v1/auth/login', () =>
        HttpResponse.json({ errorCode: 'VALIDATION_FAILED' }, { status: 400 }),
      ),
    );

    const { user } = renderWithProviders(<LoginPage />, { route: '/login' });
    await user.type(screen.getByRole('textbox', { name: /username/i }), 'bob.checker');
    await user.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByText(/some of the details supplied are not valid/i)).toBeInTheDocument();
  });
});
