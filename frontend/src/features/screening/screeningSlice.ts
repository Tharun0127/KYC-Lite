import { createSlice, type PayloadAction } from '@reduxjs/toolkit';
import type { HitDisposition } from '@domain/domain';

/**
 * The checker's in-progress work on the hits panel.
 *
 * A disposition is a regulated decision that needs a written rationale, so the comment is
 * drafted here and only sent when the checker commits it. Keeping the draft in the store
 * rather than in component state means switching between hits does not lose it.
 */

export interface HitDraft {
  disposition: HitDisposition | null;
  comment: string;
}

export interface ScreeningState {
  /** Keyed by hit id. */
  drafts: Record<string, HitDraft>;
  /** The hit whose panel is expanded, if any. */
  expandedHitId: string | null;
}

const initialState: ScreeningState = { drafts: {}, expandedHitId: null };

const emptyDraft: HitDraft = { disposition: null, comment: '' };

const screeningSlice = createSlice({
  name: 'screening',
  initialState,
  reducers: {
    hitExpanded(state, action: PayloadAction<string | null>) {
      state.expandedHitId = action.payload;
    },
    dispositionSelected(
      state,
      action: PayloadAction<{ hitId: string; disposition: HitDisposition }>,
    ) {
      const draft = state.drafts[action.payload.hitId] ?? { ...emptyDraft };
      draft.disposition = action.payload.disposition;
      state.drafts[action.payload.hitId] = draft;
    },
    commentChanged(state, action: PayloadAction<{ hitId: string; comment: string }>) {
      const draft = state.drafts[action.payload.hitId] ?? { ...emptyDraft };
      draft.comment = action.payload.comment;
      state.drafts[action.payload.hitId] = draft;
    },
    draftCleared(state, action: PayloadAction<string>) {
      delete state.drafts[action.payload];
      if (state.expandedHitId === action.payload) {
        state.expandedHitId = null;
      }
    },
  },
});

export const { hitExpanded, dispositionSelected, commentChanged, draftCleared } =
  screeningSlice.actions;

export default screeningSlice.reducer;
