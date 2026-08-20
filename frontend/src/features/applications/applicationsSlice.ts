import { createSlice, type PayloadAction } from '@reduxjs/toolkit';
import type { ApplicationStatus, RiskRating } from '@domain/domain';

/**
 * Queue filters and the wizard's current step.
 *
 * Deliberately UI state only: nothing here is server data. Anything the server owns lives
 * in the RTK Query cache, so there is exactly one copy of it and no synchronisation code.
 */

export interface ApplicationsState {
  filters: {
    status: ApplicationStatus | '';
    riskRating: RiskRating | '';
    q: string;
  };
  page: number;
  wizardStep: number;
}

const initialState: ApplicationsState = {
  filters: { status: '', riskRating: '', q: '' },
  page: 0,
  wizardStep: 0,
};

const applicationsSlice = createSlice({
  name: 'applications',
  initialState,
  reducers: {
    statusFilterChanged(state, action: PayloadAction<ApplicationStatus | ''>) {
      state.filters.status = action.payload;
      // A narrowed filter almost never has the same page count, so paging resets.
      state.page = 0;
    },
    riskFilterChanged(state, action: PayloadAction<RiskRating | ''>) {
      state.filters.riskRating = action.payload;
      state.page = 0;
    },
    searchChanged(state, action: PayloadAction<string>) {
      state.filters.q = action.payload;
      state.page = 0;
    },
    filtersCleared(state) {
      state.filters = initialState.filters;
      state.page = 0;
    },
    pageChanged(state, action: PayloadAction<number>) {
      state.page = Math.max(0, action.payload);
    },
    wizardStepChanged(state, action: PayloadAction<number>) {
      state.wizardStep = action.payload;
    },
    wizardReset(state) {
      state.wizardStep = 0;
    },
  },
});

export const {
  statusFilterChanged,
  riskFilterChanged,
  searchChanged,
  filtersCleared,
  pageChanged,
  wizardStepChanged,
  wizardReset,
} = applicationsSlice.actions;

export default applicationsSlice.reducer;
