import { useCallback, useState } from 'react';
import { tripAPI } from '../services/api';
import { errorMessage } from '../services/uploadImages';

/**
 * Opt-in trip sharing. A trip is private until the owner opens the share dialog from here;
 * "Stop sharing" makes it private again and the old link stops working.
 *
 * @param {() => Promise<number|null>} ensureSaved saves the trip if needed, returns its id or null
 * @param {(message: string, type?: string) => void} notify
 */
export default function useTripSharing(ensureSaved, notify) {
  const [share, setShare] = useState({ isOpen: false, uuid: null, tripId: null });

  const open = useCallback(async () => {
    const tripId = await ensureSaved();
    if (!tripId) return; // ensureSaved already told the user why
    try {
      const res = await tripAPI.shareTrip(tripId);
      setShare({ isOpen: true, uuid: res.data.shareUuid, tripId });
    } catch (err) {
      notify(errorMessage(err, 'Could not create a share link.'), 'error');
    }
  }, [ensureSaved, notify]);

  const close = useCallback(() => setShare((prev) => ({ ...prev, isOpen: false })), []);

  const stop = useCallback(async () => {
    try {
      await tripAPI.unshareTrip(share.tripId);
      setShare({ isOpen: false, uuid: null, tripId: null });
      notify('Sharing stopped. The old link no longer works.');
    } catch (err) {
      notify(errorMessage(err, 'Could not stop sharing.'), 'error');
    }
  }, [share.tripId, notify]);

  return { isOpen: share.isOpen, shareUuid: share.uuid, open, close, stop };
}
