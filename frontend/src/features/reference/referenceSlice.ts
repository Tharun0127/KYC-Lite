import { createSlice, type PayloadAction } from '@reduxjs/toolkit';

/**
 * Presentation preferences for the reference pick-lists.
 *
 * The country and industry data themselves are cached by RTK Query; what belongs here is
 * only how the wizard is currently choosing to show them.
 */

export interface ReferenceState {
  /** Filters the country picker to FATF-listed jurisdictions. */
  onlyListedJurisdictions: boolean;
  /** Free-text filter applied to both pick-lists. */
  filter: string;
}

const initialState: ReferenceState = { onlyListedJurisdictions: false, filter: '' };

const referenceSlice = createSlice({
  name: 'reference',
  initialState,
  reducers: {
    listedJurisdictionsToggled(state, action: PayloadAction<boolean>) {
      state.onlyListedJurisdictions = action.payload;
    },
    referenceFilterChanged(state, action: PayloadAction<string>) {
      state.filter = action.payload;
    },
  },
});

export const { listedJurisdictionsToggled, referenceFilterChanged } = referenceSlice.actions;

export default referenceSlice.reducer;
