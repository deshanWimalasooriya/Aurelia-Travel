import React, { useState, useEffect, useMemo, useRef } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { motion, AnimatePresence, Reorder } from 'framer-motion';
import {
  Sparkles, Calendar, Users, Car, Bus, MapPin, BedDouble,
  Trash2, RefreshCw, ArrowUp, ArrowDown, GripVertical,
  Edit3, Check, X, DollarSign, Clock, Compass, Search,
  Route, CheckCircle2, ArrowLeft, Plus, Star
} from 'lucide-react';

import SurpriseTripMap from '../components/smart-plan/SurpriseTripMap';
import TripPlannerPanel from '../components/smart-plan/TripPlannerPanel';
import SkeletonCard from '../components/ui/SkeletonCard';
import {
  generateExtensionDays,
  getAlternativeStops,
  recalculateTripTotals
} from '../data/dummySurpriseTrips';
import { smartPlanAPI, tripAPI } from '../services/api';
import { normalizeServerStop, serializeUiTripForBackend } from '../utils/tripMapper';

const STORAGE_KEY = 'aurelia_active_trip';

const EXTEND_LOADING_STEPS = [
  { label: 'Finding unvisited nearby Sri Lankan gems...', icon: Compass },
  { label: 'Matching extra nights & seamless route stops...', icon: Search },
  { label: 'Extending your ordered itinerary & map polyline...', icon: Route }
];

function loadInitialTrip(locationState) {
  if (locationState?.trip) {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(locationState.trip));
    } catch (e) {
      // Ignore storage quota issues
    }
    return recalculateTripTotals(locationState.trip);
  }

  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw) {
      return recalculateTripTotals(JSON.parse(raw));
    }
  } catch (e) {
    console.warn('Could not parse saved trip from localStorage:', e);
  }
  return null;
}

export default function TripDashboard() {
  const location = useLocation();
  const navigate = useNavigate();

  const [trip, setTrip] = useState(() => loadInitialTrip(location.state));
  const [activeDayFilter, setActiveDayFilter] = useState('all');
  const [mobileTab, setMobileTab] = useState('itinerary');
  const [focusedStop, setFocusedStop] = useState(null);

  // Title rename state
  const [isEditingTitle, setIsEditingTitle] = useState(false);
  const [titleDraft, setTitleDraft] = useState('');

  // Per-stop inline note editing state
  const [editingNoteUid, setEditingNoteUid] = useState(null);
  const [noteDraft, setNoteDraft] = useState('');

  // Swap modal state
  const [swapTarget, setSwapTarget] = useState(null); // { dayNumber, stop }

  // Extend Trip drawer state
  const [isExtendOpen, setIsExtendOpen] = useState(false);
  const [isExtending, setIsExtending] = useState(false);
  const [extendStepIndex, setExtendStepIndex] = useState(0);
  const extendTimerRef = useRef(null);

  // Toast feedback
  const [toastMsg, setToastMsg] = useState(null);
  const showToast = (msg) => {
    setToastMsg(msg);
    setTimeout(() => setToastMsg(null), 3200);
  };

  // Persist every trip customization to localStorage
  useEffect(() => {
    if (!trip) return;
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(trip));
    } catch (e) {
      console.warn('Failed to persist trip updates:', e);
    }
  }, [trip]);

  // Cycle loading steps while extending trip
  useEffect(() => {
    let interval;
    if (isExtending) {
      setExtendStepIndex(0);
      interval = setInterval(() => {
        setExtendStepIndex(prev => Math.min(EXTEND_LOADING_STEPS.length - 1, prev + 1));
      }, 850);
    }
    return () => clearInterval(interval);
  }, [isExtending]);

  useEffect(() => {
    return () => {
      if (extendTimerRef.current) clearTimeout(extendTimerRef.current);
    };
  }, []);

  // Build global stop number lookup matching SurpriseTripMap pins (1, 2, 3...)
  const placeNumberByUid = useMemo(() => {
    const map = {};
    let count = 0;
    (trip?.days || []).forEach(day => {
      (day.stops || []).forEach((stop, idx) => {
        if (stop.type === 'place') {
          count += 1;
          const key = stop.uid || `${stop.id}-${day.dayNumber}-${idx}`;
          map[key] = count;
        }
      });
    });
    return map;
  }, [trip]);

  // Budget Health Calculations
  const budgetStats = useMemo(() => {
    const target = Number(trip?.budget || 300);
    const total = Number(trip?.totalEstimatedCost || 0);
    const ratio = target > 0 ? total / target : 0;
    const percentUsed = Math.min(100, Math.round(ratio * 100));
    const diff = target - total;

    let barColor = 'bg-emerald-500';
    let badgeClass = 'bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border-emerald-200 dark:border-emerald-800';
    let statusText = `$${Math.abs(diff)} under budget`;

    if (ratio > 1) {
      barColor = 'bg-rose-500';
      badgeClass = 'bg-rose-50 dark:bg-rose-950/60 text-rose-700 dark:text-rose-300 border-rose-200 dark:border-rose-800';
      statusText = `$${Math.abs(diff)} over budget`;
    } else if (ratio >= 0.85) {
      barColor = 'bg-amber-500';
      badgeClass = 'bg-amber-50 dark:bg-amber-950/60 text-amber-700 dark:text-amber-300 border-amber-200 dark:border-amber-800';
      statusText = `$${Math.abs(diff)} left (near limit)`;
    }

    return { target, total, percentUsed, barColor, badgeClass, statusText };
  }, [trip]);

  // Swap Alternatives
  const swapOptions = useMemo(() => {
    if (!swapTarget || !trip) return [];
    const usedIds = [];
    (trip.days || []).forEach(d => {
      (d.stops || []).forEach(s => usedIds.push(s.id));
    });
    return getAlternativeStops(trip.destination, swapTarget.stop.type, usedIds);
  }, [swapTarget, trip]);

  // ==========================================================================
  // CUSTOMIZATION HANDLERS
  // ==========================================================================
  const updateTripSafely = (updater) => {
    setTrip(prev => {
      if (!prev) return prev;
      const next = updater(prev);
      return recalculateTripTotals(next);
    });
  };

  const handleSaveTitle = () => {
    const trimmed = titleDraft.trim();
    if (trimmed) {
      updateTripSafely(prev => ({ ...prev, tripTitle: trimmed }));
      showToast('Trip title updated');
    }
    setIsEditingTitle(false);
  };

  const handleReorderDayStops = (dayNumber, newStops) => {
    updateTripSafely(prev => ({
      ...prev,
      days: prev.days.map(d =>
        d.dayNumber === dayNumber ? { ...d, stops: newStops } : d
      )
    }));
  };

  const handleMoveStop = (dayNumber, index, direction) => {
    updateTripSafely(prev => ({
      ...prev,
      days: prev.days.map(d => {
        if (d.dayNumber !== dayNumber) return d;
        const targetIdx = index + direction;
        if (targetIdx < 0 || targetIdx >= d.stops.length) return d;
        const copy = [...d.stops];
        const [moved] = copy.splice(index, 1);
        copy.splice(targetIdx, 0, moved);
        return { ...d, stops: copy };
      })
    }));
  };

  const handleDeleteStop = (dayNumber, stopUid) => {
    const targetDay = (trip?.days || []).find(d => d.dayNumber === dayNumber);
    const removedStop = (targetDay?.stops || []).find(s => s.uid === stopUid);

    updateTripSafely(prev => ({
      ...prev,
      days: prev.days.map(d =>
        d.dayNumber === dayNumber
          ? { ...d, stops: d.stops.filter(s => s.uid !== stopUid) }
          : d
      )
    }));

    if (removedStop) {
      tripAPI.sendFeedback({
        tripId: trip?.id,
        destinationCity: trip?.destination,
        itemType: removedStop.type === 'hotel' ? 'HOTEL' : 'PLACE',
        referenceId: removedStop.reference_id || removedStop.id,
        actionType: 'DELETED',
        rewardSignal: -1.0
      }).catch(() => {});
    }
    showToast('Stop removed from itinerary');
  };

  const handleSaveNote = (dayNumber, stopUid) => {
    updateTripSafely(prev => ({
      ...prev,
      days: prev.days.map(d =>
        d.dayNumber === dayNumber
          ? {
              ...d,
              stops: d.stops.map(s =>
                s.uid === stopUid ? { ...s, userNote: noteDraft.trim() } : s
              )
            }
          : d
      )
    }));
    setEditingNoteUid(null);
    showToast('Personal note saved');
  };

  const handleApplySwap = (replacement) => {
    if (!swapTarget) return;
    const { dayNumber, stop } = swapTarget;

    updateTripSafely(prev => ({
      ...prev,
      days: prev.days.map(d => {
        if (d.dayNumber !== dayNumber) return d;
        return {
          ...d,
          stops: d.stops.map(s =>
            s.uid === stop.uid
              ? {
                  ...replacement,
                  uid: `${replacement.id}_swap_${Date.now()}`,
                  dayNumber,
                  cost: replacement.type === 'hotel' ? replacement.pricePerNight : replacement.cost,
                  userNote: s.userNote || ''
                }
              : s
          )
        };
      })
    }));

    setSwapTarget(null);
    tripAPI.sendFeedback({
      tripId: trip?.id,
      destinationCity: trip?.destination,
      itemType: stop.type === 'hotel' ? 'HOTEL' : 'PLACE',
      referenceId: stop.reference_id || stop.id,
      actionType: 'SWAPPED_OUT',
      rewardSignal: -1.0
    }).catch(() => {});
    tripAPI.sendFeedback({
      tripId: trip?.id,
      destinationCity: trip?.destination,
      itemType: replacement.type === 'hotel' ? 'HOTEL' : 'PLACE',
      referenceId: replacement.reference_id || replacement.id,
      actionType: 'SWAPPED_IN',
      rewardSignal: 1.0
    }).catch(() => {});
    showToast(`Swapped to ${replacement.name}`);
  };

  // Extend Trip via live Spring Boot -> FastAPI ML /extend endpoint with dummy fallback
  const handleExtendTrip = async (extendPrefs) => {
    setIsExtending(true);
    if (extendTimerRef.current) clearTimeout(extendTimerRef.current);

    const minDelay = new Promise((resolve) => {
      extendTimerRef.current = setTimeout(resolve, 1200);
    });

    const excludePlaceIds = [];
    (trip?.days || []).forEach(d => {
      (d.stops || []).forEach(s => {
        if (s.type === 'place' && Number.isFinite(Number(s.reference_id || s.id))) {
          excludePlaceIds.push(Number(s.reference_id || s.id));
        }
      });
    });

    try {
      const apiPromise = smartPlanAPI.extend({
        destination: trip?.destination,
        extraDays: extendPrefs.days,
        extraBudget: extendPrefs.budget,
        currentDayCount: trip?.days?.length || 2,
        hasVehicle: extendPrefs.hasVehicle,
        partners: trip?.partners || extendPrefs.partners,
        vibes: extendPrefs.vibes,
        description: extendPrefs.description,
        excludePlaceIds
      });

      const [res] = await Promise.all([apiPromise, minDelay]);
      if (res?.data?.addedDays?.length) {
        const mappedDays = res.data.addedDays.map(d => ({
          dayNumber: Number(d.day),
          theme: d.title || `Extended Day ${d.day}`,
          weather: d.weather || res.data.weatherSummary || null,
          stops: (d.items || []).map((item, idx) => normalizeServerStop(item, Number(d.day), idx))
        }));

        updateTripSafely(prev => ({
          ...prev,
          budget: Number(prev.budget || 0) + Number(extendPrefs.budget || 0),
          weatherSummary: res.data.weatherSummary || prev.weatherSummary,
          days: [...(prev.days || []), ...mappedDays],
          vibes: Array.from(new Set([...(prev.vibes || []), ...(extendPrefs.vibes || [])]))
        }));

        setIsExtending(false);
        setIsExtendOpen(false);
        setActiveDayFilter('all');
        showToast(`Added ${mappedDays.length} weather-aware day(s) to ${trip.destination}!`);
        return;
      }
    } catch (err) {
      await minDelay;
      console.warn('Extend API fallback engaged:', err?.message || err);
    }

    const { addedDays, addedBudget, extensionSummary } = generateExtensionDays(trip, extendPrefs);
    updateTripSafely(prev => ({
      ...prev,
      budget: Number(prev.budget || 0) + Number(addedBudget || 0),
      days: [...(prev.days || []), ...addedDays],
      vibes: Array.from(new Set([...(prev.vibes || []), ...(extendPrefs.vibes || [])]))
    }));

    setIsExtending(false);
    setIsExtendOpen(false);
    setActiveDayFilter('all');
    showToast(extensionSummary);
  };

  const handleSaveCloudTrip = async () => {
    try {
      const res = await tripAPI.saveTrip(serializeUiTripForBackend(trip));
      if (res?.data?.tripId) {
        setTrip(prev => ({ ...prev, id: res.data.tripId, shareUuid: res.data.shareUuid }));
        showToast('Trip synced to your Aurelia cloud account!');
      }
    } catch {
      showToast('Saved locally (login to sync across devices)');
    }
  };

  // ==========================================================================
  // EMPTY STATE (No Confirmed Trip Yet)
  // ==========================================================================
  if (!trip) {
    return (
      <div className="w-full h-full flex items-center justify-center p-6 bg-slate-50 dark:bg-slate-950">
        <motion.div
          initial={{ opacity: 0, y: 16 }}
          animate={{ opacity: 1, y: 0 }}
          className="max-w-md w-full bg-white/90 dark:bg-slate-900/90 backdrop-blur-xl border border-slate-200 dark:border-slate-800 rounded-3xl p-8 shadow-2xl text-center space-y-5"
        >
          <div className="w-16 h-16 mx-auto rounded-2xl bg-gradient-to-tr from-blue-600 to-indigo-600 text-white flex items-center justify-center shadow-lg shadow-blue-500/25">
            <Compass size={30} />
          </div>
          <div className="space-y-2">
            <h1 className="text-2xl font-black text-slate-900 dark:text-white">
              No Active Trip Selected
            </h1>
            <p className="text-xs text-slate-500 dark:text-slate-400 leading-relaxed">
              Launch the AI Surprise Trip Planner to discover your ideal Sri Lankan getaway, then confirm it to customize stops and extend your days here.
            </p>
          </div>
          <button
            type="button"
            onClick={() => navigate('/travel-plan')}
            className="w-full py-3 px-5 rounded-xl bg-gradient-to-r from-blue-600 to-indigo-600 hover:from-blue-700 hover:to-indigo-700 text-white text-xs font-black shadow-lg shadow-blue-500/25 flex items-center justify-center gap-2 transition cursor-pointer"
          >
            <Sparkles size={15} />
            <span>Open Surprise Trip Planner</span>
          </button>
        </motion.div>
      </div>
    );
  }

  const visibleDays =
    activeDayFilter === 'all'
      ? trip.days || []
      : (trip.days || []).filter(d => d.dayNumber === activeDayFilter);

  return (
    <div className="relative w-full h-full flex flex-col overflow-hidden bg-slate-50 dark:bg-slate-950">
      
      {/* Toast Notification */}
      <AnimatePresence>
        {toastMsg && (
          <motion.div
            initial={{ opacity: 0, y: -16, x: '-50%' }}
            animate={{ opacity: 1, y: 0, x: '-50%' }}
            exit={{ opacity: 0, y: -16, x: '-50%' }}
            className="fixed top-20 left-1/2 z-[2500] px-4 py-2 rounded-2xl bg-emerald-600 text-white text-xs font-bold shadow-xl flex items-center gap-2"
          >
            <CheckCircle2 size={14} />
            <span>{toastMsg}</span>
          </motion.div>
        )}
      </AnimatePresence>

      {/* ==================================================================== */}
      {/* TOP BAR: NAVIGATION, TITLE RENAME & EXTEND TRIP CTA                  */}
      {/* ==================================================================== */}
      <div className="px-4 md:px-6 py-3 bg-white/95 dark:bg-slate-900/95 border-b border-slate-200/80 dark:border-slate-800 flex flex-wrap items-center justify-between gap-3 z-30 backdrop-blur-md">
        <div className="flex items-center gap-3 min-w-0">
          <button
            type="button"
            onClick={() => navigate('/travel-plan')}
            className="p-2 rounded-xl bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 hover:text-blue-600 transition cursor-pointer"
            title="Back to Smart Plan"
          >
            <ArrowLeft size={16} />
          </button>

          <div className="min-w-0">
            {isEditingTitle ? (
              <div className="flex items-center gap-1.5">
                <input
                  type="text"
                  value={titleDraft}
                  onChange={(e) => setTitleDraft(e.target.value)}
                  onKeyDown={(e) => e.key === 'Enter' && handleSaveTitle()}
                  autoFocus
                  className="px-2.5 py-1 rounded-lg border border-blue-500 bg-white dark:bg-slate-800 text-sm font-bold text-slate-900 dark:text-white outline-none"
                />
                <button
                  type="button"
                  onClick={handleSaveTitle}
                  className="p-1.5 rounded-lg bg-emerald-600 text-white cursor-pointer"
                >
                  <Check size={13} />
                </button>
                <button
                  type="button"
                  onClick={() => setIsEditingTitle(false)}
                  className="p-1.5 rounded-lg bg-slate-200 dark:bg-slate-700 text-slate-700 dark:text-slate-200 cursor-pointer"
                >
                  <X size={13} />
                </button>
              </div>
            ) : (
              <div className="flex items-center gap-2">
                <h1 className="text-base md:text-lg font-black text-slate-900 dark:text-white truncate">
                  {trip.tripTitle}
                </h1>
                <button
                  type="button"
                  onClick={() => {
                    setTitleDraft(trip.tripTitle);
                    setIsEditingTitle(true);
                  }}
                  className="p-1 rounded-lg text-slate-400 hover:text-blue-600 dark:hover:text-blue-400 transition cursor-pointer"
                  title="Rename Trip"
                >
                  <Edit3 size={13} />
                </button>
              </div>
            )}

            <div className="flex flex-wrap items-center gap-2 text-[11px] font-semibold text-slate-500 dark:text-slate-400 mt-0.5">
              <span className="inline-flex items-center gap-1 text-blue-600 dark:text-blue-400 font-bold">
                <MapPin size={11} />
                {trip.destination}, Sri Lanka
              </span>
              <span>•</span>
              <span className="inline-flex items-center gap-1">
                <Calendar size={11} />
                {trip.days?.length || trip.daysCount} Days
              </span>
              <span>•</span>
              <span className="inline-flex items-center gap-1">
                <Users size={11} />
                {trip.partners}
              </span>
              <span>•</span>
              <span className="inline-flex items-center gap-1">
                {trip.hasVehicle ? <Car size={11} /> : <Bus size={11} />}
                {trip.hasVehicle ? 'Own Vehicle' : 'Local Transport'}
              </span>
              {trip.startLocation && (
                <>
                  <span>•</span>
                  <span className="text-slate-600 dark:text-slate-300">
                    {trip.startLocation} → {trip.isRoundTrip ? `${trip.endLocation || trip.startLocation} (Round Trip)` : (trip.endLocation || trip.startLocation)}
                  </span>
                </>
              )}
              {trip.weatherSummary && (
                <>
                  <span>•</span>
                  <span className="px-2 py-0.5 rounded-md bg-sky-50 dark:bg-sky-950/60 text-sky-700 dark:text-sky-300 border border-sky-200/70 dark:border-sky-800/60">
                    🌦 {trip.weatherSummary.condition} ({trip.weatherSummary.tempMaxC}°C)
                  </span>
                </>
              )}
            </div>
          </div>
        </div>

        {/* Right Header Actions */}
        <div className="flex items-center gap-2 flex-shrink-0">
          <button
            type="button"
            onClick={handleSaveCloudTrip}
            className="px-3 py-2 rounded-xl bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200 text-xs font-bold hover:border-blue-400 transition cursor-pointer"
          >
            Save Trip
          </button>
          <button
            type="button"
            onClick={() => setIsExtendOpen(true)}
            className="px-4 py-2 rounded-xl bg-gradient-to-r from-blue-600 to-indigo-600 hover:from-blue-700 hover:to-indigo-700 text-white text-xs font-black shadow-md shadow-indigo-500/25 flex items-center gap-1.5 transition cursor-pointer active:scale-[0.98]"
          >
            <Plus size={14} />
            <span>✨ Extend Trip</span>
          </button>
        </div>
      </div>

      {/* Mobile Tab Switcher (< lg) */}
      <div className="lg:hidden px-4 py-2 bg-white dark:bg-slate-900 border-b border-slate-200 dark:border-slate-800 flex gap-2">
        <button
          type="button"
          onClick={() => setMobileTab('itinerary')}
          className={`flex-1 py-2 rounded-xl text-xs font-bold transition cursor-pointer ${
            mobileTab === 'itinerary'
              ? 'bg-blue-600 text-white shadow-sm'
              : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
          }`}
        >
          Itinerary ({trip.days?.length || 0} Days)
        </button>
        <button
          type="button"
          onClick={() => setMobileTab('map')}
          className={`flex-1 py-2 rounded-xl text-xs font-bold transition cursor-pointer ${
            mobileTab === 'map'
              ? 'bg-blue-600 text-white shadow-sm'
              : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
          }`}
        >
          Interactive Map
        </button>
      </div>

      {/* ==================================================================== */}
      {/* SPLIT SCREEN: 55% LEFT CUSTOMIZATION WORKSPACE + 45% RIGHT MAP       */}
      {/* ==================================================================== */}
      <div className="flex-1 flex flex-col lg:flex-row overflow-hidden relative">
        
        {/* LEFT MANAGEMENT AREA */}
        <div
          className={`w-full lg:w-[55%] h-full overflow-y-auto floating-glass-scroll p-4 md:p-6 space-y-5 border-r border-slate-200/70 dark:border-slate-800 ${
            mobileTab === 'itinerary' ? 'block' : 'hidden lg:block'
          }`}
        >
          {/* Live Budget Health Card */}
          <div className="p-4 rounded-2xl bg-white/90 dark:bg-slate-900/90 backdrop-blur-md border border-slate-200/80 dark:border-slate-800 shadow-sm space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <span className="text-[11px] font-black uppercase tracking-wider text-slate-400">
                  Live Budget Health
                </span>
                <div className="flex items-baseline gap-2 mt-0.5">
                  <span className="text-2xl font-black text-slate-900 dark:text-white">
                    ${budgetStats.total}
                  </span>
                  <span className="text-xs font-bold text-slate-400">
                    / ${budgetStats.target} target
                  </span>
                </div>
              </div>

              <span className={`px-3 py-1 rounded-full text-xs font-bold border ${budgetStats.badgeClass}`}>
                {budgetStats.statusText}
              </span>
            </div>

            <div className="w-full h-2.5 rounded-full bg-slate-100 dark:bg-slate-800 overflow-hidden">
              <div
                className={`h-full rounded-full transition-all duration-500 ${budgetStats.barColor}`}
                style={{ width: `${budgetStats.percentUsed}%` }}
              />
            </div>

            <div className="flex flex-wrap items-center justify-between gap-2 text-[11px] font-semibold text-slate-600 dark:text-slate-300 pt-1">
              <span>Stays: <strong>${trip.lodgingTotal || 0}</strong></span>
              <span>Activities: <strong>${trip.activitiesTotal || 0}</strong></span>
              <span>Transport Est.: <strong>${trip.transportEstimate || 0}</strong></span>
              <div className="flex flex-wrap gap-1">
                {(trip.vibes || []).map(v => (
                  <span
                    key={v}
                    className="px-2 py-0.5 rounded-md bg-indigo-50 dark:bg-indigo-950/60 text-indigo-600 dark:text-indigo-300 text-[10px] font-bold"
                  >
                    {v}
                  </span>
                ))}
              </div>
            </div>
          </div>

          {/* Day Filter Tabs */}
          <div className="flex items-center gap-1.5 overflow-x-auto pb-1">
            <button
              type="button"
              onClick={() => setActiveDayFilter('all')}
              className={`px-3.5 py-1.5 rounded-xl text-xs font-bold transition cursor-pointer flex-shrink-0 ${
                activeDayFilter === 'all'
                  ? 'bg-slate-900 dark:bg-blue-600 text-white shadow-sm'
                  : 'bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-300'
              }`}
            >
              All Days ({trip.days?.length || 0})
            </button>
            {(trip.days || []).map(d => (
              <button
                key={d.dayNumber}
                type="button"
                onClick={() => setActiveDayFilter(d.dayNumber)}
                className={`px-3.5 py-1.5 rounded-xl text-xs font-bold transition cursor-pointer flex-shrink-0 ${
                  activeDayFilter === d.dayNumber
                    ? 'bg-blue-600 text-white shadow-sm'
                    : 'bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-300'
                }`}
              >
                Day {d.dayNumber}
              </button>
            ))}
          </div>

          {/* Day Sections + Drag-and-Drop Stop Cards */}
          <div className="space-y-6 pb-8">
            {visibleDays.map(day => (
              <div
                key={day.dayNumber}
                className="rounded-2xl bg-white/80 dark:bg-slate-900/80 border border-slate-200/80 dark:border-slate-800 p-4 space-y-3 shadow-xs"
              >
                <div className="flex items-center justify-between pb-2 border-b border-slate-100 dark:border-slate-800">
                  <div>
                    <span className="text-[10px] font-black uppercase tracking-wider text-blue-600 dark:text-blue-400">
                      Day {day.dayNumber} Schedule
                    </span>
                    <h2 className="text-sm font-black text-slate-900 dark:text-white">
                      {day.title}
                    </h2>
                  </div>
                  <span className="text-[11px] font-bold text-slate-400">
                    {day.stops?.length || 0} stops
                  </span>
                </div>

                {(!day.stops || day.stops.length === 0) ? (
                  <p className="text-xs text-slate-400 italic py-4 text-center">
                    All stops removed from Day {day.dayNumber}. Click &ldquo;Extend Trip&rdquo; to add more stops.
                  </p>
                ) : (
                  <Reorder.Group
                    axis="y"
                    values={day.stops}
                    onReorder={(newOrder) => handleReorderDayStops(day.dayNumber, newOrder)}
                    className="space-y-2.5"
                  >
                    {day.stops.map((stop, idx) => {
                      const isHotel = stop.type === 'hotel';
                      const key = stop.uid || `${stop.id}-${day.dayNumber}-${idx}`;
                      const seqNum = placeNumberByUid[key];
                      const isEditingThisNote = editingNoteUid === stop.uid;

                      return (
                        <Reorder.Item
                          key={key}
                          value={stop}
                          className="group rounded-xl bg-white dark:bg-slate-800/90 border border-slate-200/80 dark:border-slate-700/80 p-3 shadow-2xs hover:shadow-md transition"
                        >
                          <div className="flex items-start gap-3">
                            {/* Drag Handle + Sequence Badge */}
                            <div className="flex flex-col items-center gap-1.5 pt-0.5 flex-shrink-0">
                              <GripVertical size={14} className="text-slate-300 dark:text-slate-600 cursor-grab active:cursor-grabbing" />
                              <span
                                className={`w-7 h-7 rounded-full text-white text-xs font-black flex items-center justify-center shadow-xs ${
                                  isHotel
                                    ? 'bg-gradient-to-br from-indigo-500 to-violet-600'
                                    : 'bg-gradient-to-br from-orange-500 to-rose-500'
                                }`}
                              >
                                {isHotel ? <BedDouble size={13} /> : seqNum}
                              </span>
                            </div>

                            {/* Thumbnail */}
                            {stop.image && (
                              <img
                                src={stop.image}
                                alt={stop.name}
                                onClick={() => setFocusedStop(stop)}
                                className="w-16 h-16 rounded-xl object-cover flex-shrink-0 cursor-pointer border border-slate-200/60 dark:border-slate-700"
                              />
                            )}

                            {/* Details */}
                            <div className="flex-1 min-w-0">
                              <div className="flex items-start justify-between gap-2">
                                <button
                                  type="button"
                                  onClick={() => {
                                    setFocusedStop({ ...stop, dayNumber: day.dayNumber });
                                    if (window.innerWidth < 1024) setMobileTab('map');
                                  }}
                                  className="text-left cursor-pointer group-hover:text-blue-600 dark:group-hover:text-blue-400 transition"
                                >
                                  <h3 className="text-xs md:text-sm font-bold text-slate-900 dark:text-white leading-snug">
                                    {stop.name}
                                  </h3>
                                </button>

                                <span className="text-xs font-black text-emerald-600 dark:text-emerald-400 flex-shrink-0">
                                  {isHotel
                                    ? `$${stop.pricePerNight ?? stop.cost}/nt`
                                    : Number(stop.cost) > 0
                                      ? `$${stop.cost}`
                                      : 'Free'}
                                </span>
                              </div>

                              <div className="flex flex-wrap items-center gap-2 text-[11px] text-slate-500 dark:text-slate-400 mt-1">
                                <span
                                  className={`px-2 py-0.5 rounded-md font-bold text-[10px] ${
                                    isHotel
                                      ? 'bg-indigo-50 dark:bg-indigo-950/60 text-indigo-600 dark:text-indigo-300'
                                      : 'bg-orange-50 dark:bg-orange-950/60 text-orange-600 dark:text-orange-300'
                                  }`}
                                >
                                  {isHotel ? 'Accommodation' : stop.category}
                                </span>
                                {stop.duration && !isHotel && (
                                  <span className="inline-flex items-center gap-1">
                                    <Clock size={11} />
                                    {stop.duration}
                                  </span>
                                )}
                                {stop.rating && (
                                  <span className="inline-flex items-center gap-0.5 text-amber-500 font-bold">
                                    <Star size={11} fill="currentColor" />
                                    {stop.rating}
                                  </span>
                                )}
                              </div>

                              {/* Personal Note Inline Editor */}
                              {isEditingThisNote ? (
                                <div className="mt-2 flex items-center gap-1.5">
                                  <input
                                    type="text"
                                    value={noteDraft}
                                    onChange={(e) => setNoteDraft(e.target.value)}
                                    onKeyDown={(e) => e.key === 'Enter' && handleSaveNote(day.dayNumber, stop.uid)}
                                    placeholder="Add a personal reminder..."
                                    className="flex-1 px-2.5 py-1.5 rounded-lg border border-blue-400 bg-slate-50 dark:bg-slate-900 text-xs text-slate-900 dark:text-white outline-none"
                                  />
                                  <button
                                    type="button"
                                    onClick={() => handleSaveNote(day.dayNumber, stop.uid)}
                                    className="px-2.5 py-1.5 rounded-lg bg-blue-600 text-white text-[11px] font-bold cursor-pointer"
                                  >
                                    Save
                                  </button>
                                  <button
                                    type="button"
                                    onClick={() => setEditingNoteUid(null)}
                                    className="px-2 py-1.5 rounded-lg bg-slate-200 dark:bg-slate-700 text-slate-700 dark:text-slate-200 text-[11px] font-bold cursor-pointer"
                                  >
                                    Cancel
                                  </button>
                                </div>
                              ) : (
                                stop.userNote && (
                                  <p className="mt-1.5 text-[11px] italic text-slate-500 dark:text-slate-400 bg-slate-50 dark:bg-slate-900/60 px-2.5 py-1 rounded-lg">
                                    {stop.userNote}
                                  </p>
                                )
                              )}

                              {/* Stop Action Row */}
                              <div className="flex flex-wrap items-center gap-1.5 mt-2.5 pt-2 border-t border-slate-100 dark:border-slate-700/60">
                                <button
                                  type="button"
                                  onClick={() => handleMoveStop(day.dayNumber, idx, -1)}
                                  disabled={idx === 0}
                                  className="p-1.5 rounded-lg bg-slate-100 dark:bg-slate-700/70 text-slate-600 dark:text-slate-300 hover:bg-slate-200 disabled:opacity-35 cursor-pointer"
                                  title="Move Earlier"
                                >
                                  <ArrowUp size={12} />
                                </button>
                                <button
                                  type="button"
                                  onClick={() => handleMoveStop(day.dayNumber, idx, 1)}
                                  disabled={idx === day.stops.length - 1}
                                  className="p-1.5 rounded-lg bg-slate-100 dark:bg-slate-700/70 text-slate-600 dark:text-slate-300 hover:bg-slate-200 disabled:opacity-35 cursor-pointer"
                                  title="Move Later"
                                >
                                  <ArrowDown size={12} />
                                </button>

                                <button
                                  type="button"
                                  onClick={() => {
                                    setEditingNoteUid(stop.uid);
                                    setNoteDraft(stop.userNote || '');
                                  }}
                                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-slate-100 dark:bg-slate-700/70 text-slate-700 dark:text-slate-200 hover:bg-slate-200 text-[11px] font-semibold cursor-pointer"
                                >
                                  <Edit3 size={11} />
                                  <span>{stop.userNote ? 'Edit Note' : 'Add Note'}</span>
                                </button>

                                <button
                                  type="button"
                                  onClick={() => setSwapTarget({ dayNumber: day.dayNumber, stop })}
                                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-blue-50 dark:bg-blue-950/60 text-blue-700 dark:text-blue-300 hover:bg-blue-100 text-[11px] font-semibold cursor-pointer"
                                >
                                  <RefreshCw size={11} />
                                  <span>Swap</span>
                                </button>

                                <button
                                  type="button"
                                  onClick={() => setFocusedStop({ ...stop, dayNumber: day.dayNumber })}
                                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-indigo-50 dark:bg-indigo-950/60 text-indigo-700 dark:text-indigo-300 hover:bg-indigo-100 text-[11px] font-semibold cursor-pointer"
                                >
                                  <MapPin size={11} />
                                  <span>Locate</span>
                                </button>

                                <button
                                  type="button"
                                  onClick={() => handleDeleteStop(day.dayNumber, stop.uid)}
                                  className="ml-auto inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-rose-50 dark:bg-rose-950/50 text-rose-600 dark:text-rose-400 hover:bg-rose-100 text-[11px] font-semibold cursor-pointer"
                                  title="Delete Stop"
                                >
                                  <Trash2 size={11} />
                                  <span>Delete</span>
                                </button>
                              </div>
                            </div>
                          </div>
                        </Reorder.Item>
                      );
                    })}
                  </Reorder.Group>
                )}
              </div>
            ))}
          </div>
        </div>

        {/* RIGHT INTERACTIVE MAP AREA */}
        <div
          className={`w-full lg:w-[45%] h-full relative ${
            mobileTab === 'map' ? 'block' : 'hidden lg:block'
          }`}
        >
          <SurpriseTripMap
            trip={trip}
            hasLeftOverlay={false}
            focusedStop={focusedStop}
          />
        </div>

        {/* ================================================================== */}
        {/* EXTEND TRIP OVERLAY DRAWER (Reusing TripPlannerPanel mode="extend")*/}
        {/* ================================================================== */}
        <AnimatePresence>
          {isExtendOpen && (
            <>
              <motion.div
                initial={{ opacity: 0 }}
                animate={{ opacity: 1 }}
                exit={{ opacity: 0 }}
                onClick={() => !isExtending && setIsExtendOpen(false)}
                className="fixed inset-0 z-[1040] bg-slate-950/45 backdrop-blur-xs"
              />

              <div className="absolute inset-y-6 left-6 z-[1050] flex items-center pointer-events-none">
                <TripPlannerPanel
                  mode="extend"
                  isGenerating={isExtending}
                  initialPreferences={{
                    partners: trip.partners,
                    hasVehicle: trip.hasVehicle,
                    vibes: trip.vibes
                  }}
                  onGenerate={handleExtendTrip}
                  onClose={() => !isExtending && setIsExtendOpen(false)}
                  className="my-auto"
                />
              </div>
            </>
          )}
        </AnimatePresence>
      </div>

      {/* ==================================================================== */}
      {/* SWAP STOP ALTERNATIVES MODAL                                         */}
      {/* ==================================================================== */}
      <AnimatePresence>
        {swapTarget && (
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            className="fixed inset-0 z-[2100] flex items-center justify-center p-4 bg-slate-950/60 backdrop-blur-md"
          >
            <motion.div
              initial={{ scale: 0.94, opacity: 0 }}
              animate={{ scale: 1, opacity: 1 }}
              exit={{ scale: 0.94, opacity: 0 }}
              className="w-full max-w-md bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 rounded-2xl shadow-2xl overflow-hidden"
            >
              <div className="px-5 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
                <div>
                  <span className="text-[10px] font-black uppercase tracking-wider text-blue-600 dark:text-blue-400">
                    Swap {swapTarget.stop.type === 'hotel' ? 'Accommodation' : 'Visiting Place'}
                  </span>
                  <h3 className="text-sm font-black text-slate-900 dark:text-white">
                    Replacing: {swapTarget.stop.name}
                  </h3>
                </div>
                <button
                  type="button"
                  onClick={() => setSwapTarget(null)}
                  className="p-1.5 rounded-lg bg-slate-100 dark:bg-slate-800 text-slate-500 cursor-pointer"
                >
                  <X size={15} />
                </button>
              </div>

              <div className="p-4 space-y-2.5 max-h-[60vh] overflow-y-auto">
                {swapOptions.map(alt => (
                  <button
                    key={alt.id}
                    type="button"
                    onClick={() => handleApplySwap(alt)}
                    className="w-full p-3 rounded-xl border border-slate-200 dark:border-slate-700 hover:border-blue-500 bg-slate-50/70 dark:bg-slate-800/70 flex items-center gap-3 text-left transition cursor-pointer"
                  >
                    {alt.image && (
                      <img
                        src={alt.image}
                        alt={alt.name}
                        className="w-14 h-14 rounded-lg object-cover flex-shrink-0"
                      />
                    )}
                    <div className="flex-1 min-w-0">
                      <h4 className="text-xs font-bold text-slate-900 dark:text-white truncate">
                        {alt.name}
                      </h4>
                      <p className="text-[11px] text-slate-500 dark:text-slate-400">
                        {alt.type === 'hotel' ? alt.address : alt.category}
                      </p>
                      <div className="flex items-center gap-3 mt-1 text-[11px] font-bold">
                        <span className="text-emerald-600 dark:text-emerald-400">
                          {alt.type === 'hotel'
                            ? `$${alt.pricePerNight}/night`
                            : alt.cost > 0
                              ? `$${alt.cost}`
                              : 'Free Entry'}
                        </span>
                        <span className="text-amber-500 inline-flex items-center gap-0.5">
                          <Star size={11} fill="currentColor" />
                          {alt.rating}
                        </span>
                      </div>
                    </div>
                  </button>
                ))}
              </div>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>

      {/* ==================================================================== */}
      {/* EXTEND TRIP GENERATION ANIMATION OVERLAY                             */}
      {/* ==================================================================== */}
      <AnimatePresence>
        {isExtending && (
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            className="fixed inset-0 z-[2200] flex items-center justify-center p-4 bg-slate-950/75 backdrop-blur-xl"
          >
            <motion.div
              initial={{ scale: 0.92, opacity: 0, y: 15 }}
              animate={{ scale: 1, opacity: 1, y: 0 }}
              exit={{ scale: 0.92, opacity: 0, y: 15 }}
              transition={{ type: 'spring', damping: 25, stiffness: 300 }}
              className="w-full max-w-lg backdrop-blur-2xl bg-white/95 dark:bg-slate-900/95 border border-slate-200/80 dark:border-slate-800 rounded-3xl p-6 md:p-8 shadow-2xl text-center space-y-6"
            >
              <div className="relative w-20 h-20 mx-auto flex items-center justify-center">
                <div className="absolute inset-0 rounded-full bg-indigo-500/20 animate-ping" />
                <div className="relative w-16 h-16 rounded-2xl bg-gradient-to-tr from-blue-600 to-indigo-600 text-white flex items-center justify-center shadow-lg shadow-indigo-500/30">
                  <Sparkles size={28} className="animate-spin" style={{ animationDuration: '5s' }} />
                </div>
              </div>

              <div>
                <h3 className="text-xl md:text-2xl font-black text-slate-900 dark:text-white">
                  Extending Your <span className="text-blue-600 dark:text-blue-400">{trip.destination}</span> Trip
                </h3>
                <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
                  Appending consecutive days, new attractions, and route pins.
                </p>
              </div>

              <div className="bg-slate-100/80 dark:bg-slate-800/80 rounded-2xl p-4 border border-slate-200/60 dark:border-slate-700/60 text-left space-y-3">
                {EXTEND_LOADING_STEPS.map((step, idx) => {
                  const StepIcon = step.icon;
                  const isActive = idx === extendStepIndex;
                  const isCompleted = idx < extendStepIndex;
                  return (
                    <div
                      key={step.label}
                      className={`flex items-center gap-3 text-xs font-semibold transition-all duration-300 ${
                        isActive
                          ? 'text-blue-600 dark:text-blue-400 font-bold scale-[1.02]'
                          : isCompleted
                            ? 'text-emerald-600 dark:text-emerald-400 opacity-85'
                            : 'text-slate-400 dark:text-slate-500 opacity-45'
                      }`}
                    >
                      <div
                        className={`w-7 h-7 rounded-xl flex items-center justify-center flex-shrink-0 ${
                          isActive
                            ? 'bg-blue-600 text-white'
                            : isCompleted
                              ? 'bg-emerald-100 dark:bg-emerald-950 text-emerald-600'
                              : 'bg-slate-200 dark:bg-slate-700 text-slate-400'
                        }`}
                      >
                        {isCompleted ? <CheckCircle2 size={14} /> : <StepIcon size={14} />}
                      </div>
                      <span className="flex-1">{step.label}</span>
                    </div>
                  );
                })}
              </div>

              <div className="pt-2 border-t border-slate-100 dark:border-slate-800/80">
                <div className="grid grid-cols-2 gap-3 opacity-70 scale-95 pointer-events-none">
                  <SkeletonCard />
                  <SkeletonCard />
                </div>
              </div>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>

    </div>
  );
}
