import { useCallback, useRef, useState } from 'react';
import { tripAPI } from '../services/api';
import { serializeUiTripForBackend } from '../utils/tripMapper';
import { buildEdit, hasUnsavedChanges } from '../utils/tripEdits';

const messageOf = (err, fallback) => err?.response?.data?.message || fallback;

/**
 * Previews a swap or an added stop on a saved trip, then applies it.
 * `start` resolves to false when a preview isn't possible, so the caller can edit locally instead.
 */
export default function useTripChangePreview({ onApplied }) {
  const [state, setState] = useState(null); // { tripId, isLoading, proposal, error, isApplying }
  const requestRef = useRef(0);

  const start = useCallback(async (trip, choice) => {
    const tripId = Number(trip?.id);
    if (!Number.isInteger(tripId) || tripId <= 0) return false;

    const request = ++requestRef.current;
    const isCurrent = () => requestRef.current === request;
    setState({ tripId, isLoading: true });
    try {
      let { data: { data: view } } = await tripAPI.getEditView(tripId);
      if (hasUnsavedChanges(trip, view)) {
        // The preview must build on what the traveller sees.
        await tripAPI.saveTrip(serializeUiTripForBackend(trip));
        ({ data: { data: view } } = await tripAPI.getEditView(tripId));
      }
      const edit = buildEdit(view, choice);
      if (!edit) {
        if (isCurrent()) setState(null);
        return false;
      }
      const { data } = await tripAPI.createProposal(tripId, [edit]);
      if (isCurrent()) setState({ tripId, proposal: data.data });
    } catch (err) {
      // Signed out: the page also works without an account, on this device only.
      if (err?.response?.status === 401) {
        if (isCurrent()) setState(null);
        return false;
      }
      if (isCurrent()) setState({ tripId, error: messageOf(err, 'The preview failed. Please try again.') });
    }
    return true;
  }, []);

  const apply = async () => {
    if (!state?.proposal || state.isApplying) return;
    setState({ ...state, isApplying: true, error: null });
    try {
      const { data } = await tripAPI.applyProposal(state.tripId, state.proposal.id);
      setState(null);
      onApplied(data.data);
    } catch (err) {
      // After a refusal (409) this preview can't be applied any more, so only Close is left.
      const refused = err?.response?.status === 409;
      setState({
        ...state,
        isApplying: false,
        proposal: refused ? null : state.proposal,
        error: messageOf(err, 'The change could not be saved. Please try again.')
      });
    }
  };

  const dismiss = () => {
    requestRef.current += 1;
    // Best effort: an unused proposal expires by itself.
    if (state?.proposal) tripAPI.dismissProposal(state.tripId, state.proposal.id).catch(() => {});
    setState(null);
  };

  return { state, start, apply, dismiss };
}
