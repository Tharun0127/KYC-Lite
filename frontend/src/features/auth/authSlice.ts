import { createSlice, type PayloadAction } from '@reduxjs/toolkit';
import type { Role, TokenResponse } from '@domain/domain';

/**
 * Who is signed in, and in which role.
 *
 * The token is mirrored into sessionStorage rather than localStorage: a reload should not
 * sign the user out, but closing the tab should. Nothing else in the application reads
 * storage directly.
 */

const STORAGE_KEY = 'kyc-lite.session';

export interface AuthState {
  token: string | null;
  username: string | null;
  role: Role | null;
  expiresAt: string | null;
  /** Set when a request came back 401, so the login screen can explain why. */
  expired: boolean;
}

function readStoredSession(): AuthState {
  const empty: AuthState = { token: null, username: null, role: null, expiresAt: null, expired: false };
  try {
    const raw = globalThis.sessionStorage?.getItem(STORAGE_KEY);
    if (!raw) return empty;
    const parsed = JSON.parse(raw) as Partial<AuthState>;
    if (!parsed.token || !parsed.role) return empty;
    return { ...empty, ...parsed, expired: false };
  } catch {
    // A corrupt entry is not worth failing a page load over.
    return empty;
  }
}

function persist(state: AuthState): void {
  try {
    if (state.token) {
      globalThis.sessionStorage?.setItem(STORAGE_KEY, JSON.stringify(state));
    } else {
      globalThis.sessionStorage?.removeItem(STORAGE_KEY);
    }
  } catch {
    // Storage can be unavailable (private mode, quota); the session still works in memory.
  }
}

const authSlice = createSlice({
  name: 'auth',
  initialState: readStoredSession(),
  reducers: {
    signedIn(state, action: PayloadAction<TokenResponse>) {
      state.token = action.payload.token;
      state.username = action.payload.username;
      state.role = action.payload.role;
      state.expiresAt = action.payload.expiresAt;
      state.expired = false;
      persist(state);
    },
    signedOut(state) {
      state.token = null;
      state.username = null;
      state.role = null;
      state.expiresAt = null;
      state.expired = false;
      persist(state);
    },
    sessionExpired(state) {
      state.token = null;
      state.username = null;
      state.role = null;
      state.expiresAt = null;
      state.expired = true;
      persist(state);
    },
  },
});

export const { signedIn, signedOut, sessionExpired } = authSlice.actions;
export default authSlice.reducer;
