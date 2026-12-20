import React, { useEffect, useRef } from 'react';
import { AlertTriangle, RefreshCw, X } from 'lucide-react';
import { comparisonRows, describeChange } from '../../utils/tripEdits';

/**
 * Shows a proposed trip change with cost, distance and driving time before and after.
 * Nothing is saved until the traveller presses Apply.
 */
export default function TripChangePreview({ isLoading, proposal, error, isApplying, onApply, onDismiss }) {
  const closeRef = useRef(null);
  const dismissRef = useRef(onDismiss);

  useEffect(() => {
    dismissRef.current = isApplying ? null : onDismiss;
  });

  useEffect(() => {
    const previous = document.activeElement;
    closeRef.current?.focus();
    const onKey = (e) => e.key === 'Escape' && dismissRef.current?.();
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('keydown', onKey);
      previous?.focus?.();
    };
  }, []);

  return (
    <div className="fixed inset-0 z-[2100] flex items-center justify-center p-4 bg-slate-950/60 backdrop-blur-sm">
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="trip-change-title"
        aria-busy={isLoading || isApplying}
        className="w-full max-w-md max-h-[85vh] overflow-y-auto bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-2xl shadow-2xl p-5 space-y-4"
      >
        <div className="flex items-start justify-between gap-3">
          <div>
            <h3 id="trip-change-title" className="text-base font-bold text-slate-900 dark:text-white">Preview this change</h3>
            <p className="text-xs text-slate-600 dark:text-slate-400">Your trip stays the same until you press Apply.</p>
          </div>
          <button
            ref={closeRef}
            type="button"
            onClick={onDismiss}
            disabled={isApplying}
            aria-label="Close preview"
            className="p-1.5 rounded-lg text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer disabled:opacity-50"
          >
            <X size={16} />
          </button>
        </div>

        {isLoading && (
          <p role="status" className="flex items-center gap-2 py-6 justify-center text-sm text-slate-600 dark:text-slate-300">
            <RefreshCw size={16} className="animate-spin" /> Working out the new route and cost...
          </p>
        )}

        {error && (
          <p role="alert" className="p-3 rounded-xl text-sm bg-rose-50 dark:bg-rose-950/60 text-rose-700 dark:text-rose-300">
            {error}
          </p>
        )}

        {proposal && (
          <>
            <ul className="space-y-1 text-sm font-semibold text-slate-800 dark:text-slate-100">
              {proposal.changes.map((change, i) => (
                <li key={i}>{describeChange(change)}</li>
              ))}
            </ul>

            <table className="w-full text-sm">
              <thead>
                <tr className="text-xs text-left text-slate-500 dark:text-slate-400">
                  <th className="font-medium py-1"><span className="sr-only">Measure</span></th>
                  <th scope="col" className="font-medium py-1 text-right">Now</th>
                  <th scope="col" className="font-medium py-1 text-right">After</th>
                </tr>
              </thead>
              <tbody>
                {comparisonRows(proposal).map((row) => (
                  <tr key={row.label} className="border-t border-slate-100 dark:border-slate-800 text-slate-800 dark:text-slate-100">
                    <th scope="row" className="py-2 font-medium text-left">{row.label}</th>
                    <td className="py-2 text-right tabular-nums">{row.before}</td>
                    <td className="py-2 text-right tabular-nums font-bold">
                      {row.after}
                      {row.change && (
                        <span className={`block text-xs ${row.increased ? 'text-amber-700 dark:text-amber-300' : 'text-emerald-700 dark:text-emerald-300'}`}>
                          {row.change}
                        </span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>

            {proposal.warnings.length > 0 && (
              <ul className="p-3 rounded-xl space-y-1 text-sm bg-amber-50 dark:bg-amber-950/60 text-amber-800 dark:text-amber-200">
                {proposal.warnings.map((warning) => (
                  <li key={warning} className="flex items-start gap-2">
                    <AlertTriangle size={15} className="mt-0.5 flex-shrink-0" /> {warning}
                  </li>
                ))}
              </ul>
            )}
          </>
        )}

        <div className="flex justify-end gap-2">
          <button
            type="button"
            onClick={onDismiss}
            disabled={isApplying}
            className="px-4 py-2 rounded-xl text-sm font-semibold bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-200 cursor-pointer disabled:opacity-50"
          >
            {proposal ? 'Dismiss' : 'Close'}
          </button>
          {proposal && (
            <button
              type="button"
              onClick={onApply}
              disabled={isApplying}
              className="px-4 py-2 rounded-xl text-sm font-semibold bg-blue-600 hover:bg-blue-700 text-white cursor-pointer disabled:opacity-60"
            >
              {isApplying ? 'Applying...' : 'Apply'}
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
