import '@testing-library/jest-dom';
import { server } from './server';

/**
 * An unhandled request fails the test rather than warning. A component quietly calling an
 * endpoint nobody stubbed is exactly the drift these tests exist to catch.
 */
beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());
