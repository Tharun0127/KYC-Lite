import { combineReducers, configureStore } from '@reduxjs/toolkit';
import { setupListeners } from '@reduxjs/toolkit/query';
import { api } from './api';
import authReducer from '@features/auth/authSlice';
import applicationsReducer from '@features/applications/applicationsSlice';
import screeningReducer from '@features/screening/screeningSlice';
import referenceReducer from '@features/reference/referenceSlice';

/**
 * Four feature slices for UI state, and one RTK Query reducer for everything the server
 * owns. No component holds server data in local state, so there is never a second copy
 * to keep in step.
 *
 * The reducers are combined explicitly rather than passed to configureStore as a map, so
 * `RootState` can be derived from the reducer instead of from the store. Deriving it from
 * the store would make `createStore`'s own parameter type reference the store it returns.
 */
const rootReducer = combineReducers({
  auth: authReducer,
  applications: applicationsReducer,
  screening: screeningReducer,
  reference: referenceReducer,
  [api.reducerPath]: api.reducer,
});

export type RootState = ReturnType<typeof rootReducer>;

/**
 * Builds a store. Tests create their own so each starts from a known state rather than
 * inheriting whatever the previous test left in a module-level singleton.
 */
export function createStore(preloadedState?: Partial<RootState>) {
  const store = configureStore({
    reducer: rootReducer,
    middleware: (getDefaultMiddleware) => getDefaultMiddleware().concat(api.middleware),
    preloadedState: preloadedState as RootState | undefined,
  });
  // Refetch on reconnect and on window focus: a checker returning to a stale tab must not
  // act on a case somebody else has already decided.
  setupListeners(store.dispatch);
  return store;
}

export const store = createStore();

export type AppStore = ReturnType<typeof createStore>;
export type AppDispatch = AppStore['dispatch'];
