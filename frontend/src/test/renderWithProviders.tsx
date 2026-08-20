import { render, type RenderOptions } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactElement, ReactNode } from 'react';
import { Provider } from 'react-redux';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { createStore, type AppStore, type RootState } from '@app/store';
import type { Role } from '@domain/domain';

interface RenderConfig extends Omit<RenderOptions, 'wrapper'> {
  /** Signs a user in before rendering; omit to render as an anonymous visitor. */
  signedInAs?: { username: string; role: Role };
  /** Initial history entry, so a route with parameters can be exercised. */
  route?: string;
  /** Route pattern the element is mounted at, e.g. "/applications/:id". */
  path?: string;
  preloadedState?: Partial<RootState>;
}

/**
 * Renders a component inside a real store and router.
 *
 * Tests exercise components through the same Provider, Router and RTK Query middleware
 * the application uses, with MSW answering the network. Nothing is mocked between the
 * component and the HTTP boundary, so a test passing means the wiring works, not that
 * the mocks agree with each other.
 */
export function renderWithProviders(
  ui: ReactElement,
  {
    signedInAs,
    route = '/',
    path,
    preloadedState,
    ...options
  }: RenderConfig = {},
): { store: AppStore; user: ReturnType<typeof userEvent.setup> } & ReturnType<typeof render> {
  const store = createStore({
    ...preloadedState,
    ...(signedInAs
      ? {
          auth: {
            token: 'test-token',
            username: signedInAs.username,
            role: signedInAs.role,
            expiresAt: '2030-01-01T00:00:00Z',
            expired: false,
          },
        }
      : {}),
  });

  function Wrapper({ children }: { children: ReactNode }) {
    return (
      <Provider store={store}>
        <MemoryRouter initialEntries={[route]}>
          {path ? (
            <Routes>
              <Route path={path} element={children} />
            </Routes>
          ) : (
            children
          )}
        </MemoryRouter>
      </Provider>
    );
  }

  return {
    store,
    user: userEvent.setup(),
    ...render(ui, { wrapper: Wrapper, ...options }),
  };
}
