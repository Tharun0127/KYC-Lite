import { setupServer } from 'msw/node';
import { handlers } from './handlers';

/** One MSW server for the whole run; individual tests layer overrides on top. */
export const server = setupServer(...handlers);
