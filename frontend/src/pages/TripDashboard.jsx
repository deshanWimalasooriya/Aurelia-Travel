import React, { useState, useEffect, useMemo, useRef, useCallback } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { motion, AnimatePresence, Reorder } from 'framer-motion';
import {
  Sparkles, Calendar, Users, Car, Bus, MapPin, BedDouble,
  Trash2, RefreshCw, ArrowUp, ArrowDown, GripVertical,
  Edit3, Check, X, Clock, Compass, Search,
  Route, CheckCircle2, ArrowLeft, Plus, Star, Navigation,
  Play, Flag, ChevronDown, ChevronUp, Radio, CloudSun
} from 'lucide-react';

import SurpriseTripMap from '../components/smart-plan/SurpriseTripMap';
import TripPlannerPanel from '../components/smart-plan/TripPlannerPanel';
import TripChangePreview from '../components/smart-plan/TripChangePreview';
import SkeletonCard from '../components/ui/SkeletonCard';
import ShareTripModal from '../components/ui/ShareTripModal';
import useTripSharing from '../hooks/useTripSharing';
import useTripChangePreview from '../hooks/useTripChangePreview';
import {
  generateExtensionDays,
  getAlternativeStops,
  recalculateTripTotals
} from '../data/dummySurpriseTrips';
import { smartPlanAPI, tripAPI, toArray } from '../services/api';
import {
  normalizeServerStop,
  normalizeServerTripToUi,
  serializeUiTripForBackend
} from '../utils/tripMapper';

const STORAGE_KEY = 'aurelia_active_trip';

const EXTEND_LOADING_STEPS = [
  { label: 'Finding unvisited nearby Sri Lankan gems...', icon: Compass },
  { label: 'Matching extra nights & seamless route stops...', icon: Search },
  { label: 'Extending your Dijkstra shortest-path route...', icon: Route }
];

function calcDistanceKm(lat1, lng1, lat2, lng2) {
  const r = 6371;
  const p1 = (Number(lat1) * Math.PI) / 180;
  const p2 = (Number(lat2) * Math.PI) / 180;
  const dp = ((Number(lat2) - Number(lat1)) * Math.PI) / 180;
  const dl = ((Number(lng2) - Number(lng1)) * Math.PI) / 180;
  const a = Math.sin(dp / 2) ** 2 + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) ** 2;
  return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

function loadInitialTrip(locationState) {
  if (locationState?.trip) {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(locationState.trip));
    } catch {
      // Ignore quota errors
    }
    return recalculateTripTotals(locationState.trip, false);
  }

  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw) {
      return recalculateTripTotals(JSON.parse(raw), false);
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

  // Swap modal & Add Stop modal states
  const [swapTarget, setSwapTarget] = useState(null); // { dayNumber, stop }
  const [addStopDay, setAddStopDay] = useState(null); // dayNumber or null
  const [remoteAlternatives, setRemoteAlternatives] = useState(null); // null until loaded
  const [loadingAlternatives, setLoadingAlternatives] = useState(false);
  const [isRecalculating, setIsRecalculating] = useState(false);

  // Live GPS Tracking state
  const [gpsStatus, setGpsStatus] = useState('idle'); // idle | watching | simulated | denied | unsupported
  const [gpsTelemetry, setGpsTelemetry] = useState(null);
  const [showDemoGps, setShowDemoGps] = useState(false);
  const lastGpsSyncRef = useRef(0);

  // Extend Trip drawer state
  const [isExtendOpen, setIsExtendOpen] = useState(false);
  const [isExtending, setIsExtending] = useState(false);
  const [extendStepIndex, setExtendStepIndex] = useState(0);
  const extendTimerRef = useRef(null);

  // Toast feedback
  const [toastMsg, setToastMsg] = useState(null);
  const showToast = useCallback((msg) => {
    setToastMsg(msg);
    setTimeout(() => setToastMsg(null), 3500);
  }, []);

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

  // Fetch remote swap / add-stop alternatives cleanly when modal opens
  useEffect(() => {
    const activeModal = swapTarget
      ? { type: swapTarget.stop.type, dayNumber: swapTarget.dayNumber }
      : addStopDay
        ? { type: 'place', dayNumber: addStopDay }
        : null;

    if (!activeModal || !trip) {
      setRemoteAlternatives(null);
      return;
    }

    let cancelled = false;
    setLoadingAlternatives(true);

    const usedNumericIds = [];
    (trip.days || []).forEach(d => {
      (d.stops || []).forEach(s => {
        // Hotels and places have separate ids, so only the same kind is left out.
        const ref = Number(s.reference_id || s.id);
        if (s.type === activeModal.type && Number.isFinite(ref)) usedNumericIds.push(ref);
      });
    });

    smartPlanAPI.getAlternatives({
      city: trip.destination,
      type: activeModal.type,
      excludeIds: usedNumericIds.join(',')
    })
      .then((res) => {
        if (cancelled) return;
        const rows = toArray(res?.data, 'data');
        if (rows.length > 0) {
          setRemoteAlternatives(rows.map((item, idx) => normalizeServerStop(item, activeModal.dayNumber, idx)));
        } else {
          setRemoteAlternatives([]);
        }
      })
      .catch(() => {
        if (!cancelled) setRemoteAlternatives([]);
      })
      .finally(() => {
        if (!cancelled) setLoadingAlternatives(false);
      });

    return () => { cancelled = true; };
  }, [swapTarget, addStopDay, trip]);

  // Flatten ordered stops for Live GPS progress & stepper
  const flatStops = useMemo(() => {
    const list = [];
    let placeNum = 0;
    (trip?.days || []).forEach(day => {
      (day.stops || []).forEach((stop, idx) => {
        const isPlace = stop.type === 'place';
        if (isPlace) placeNum += 1;
        list.push({
          ...stop,
          dayNumber: day.dayNumber,
          placeSeq: isPlace ? placeNum : null,
          globalIndex: list.length,
          flatKey: stop.uid || `${stop.id}-${day.dayNumber}-${idx}`
        });
      });
    });
    return list;
  }, [trip]);

  const placeNumberByUid = useMemo(() => {
    const map = {};
    flatStops.forEach(s => {
      if (s.placeSeq) map[s.flatKey] = s.placeSeq;
    });
    return map;
  }, [flatStops]);

  // Send GPS position to backend PATCH /api/trips/{id}/location (+ local proximity fallback)
  const syncLiveCoordinates = useCallback(async (lat, lng, isSimulation = false) => {
    if (!trip) return;
    if (isSimulation) setGpsStatus('simulated');

    const numericId = Number(trip.id);
    if (Number.isFinite(numericId)) {
      try {
        const res = await tripAPI.updateLocation(numericId, { latitude: lat, longitude: lng });
        if (res?.data?.success) {
          const idx = Number(res.data.currentStopIndex || 0);
          setGpsTelemetry({
            currentStopIndex: idx,
            activeStop: res.data.activeStop,
            nextStop: res.data.nextStop,
            distanceToActiveKm: res.data.distanceToActiveKm,
            distanceToNextKm: res.data.distanceToNextKm,
            withinStopRadius: res.data.withinStopRadius,
            progressPercent: res.data.progressPercent
          });
          setTrip(prev => prev ? { ...prev, currentStopIndex: idx, lastKnownLat: lat, lastKnownLng: lng } : prev);
          if (res.data.activeStop) {
            setFocusedStop({
              ...res.data.activeStop,
              lat: Number(res.data.activeStop.latitude ?? res.data.activeStop.lat),
              lng: Number(res.data.activeStop.longitude ?? res.data.activeStop.lng)
            });
          }
          return;
        }
      } catch {
        // Engage local proximity tracking fallback cleanly
      }
    }

    // Local proximity computation (offline / guest trip)
    if (flatStops.length > 0) {
      let closestIdx = 0;
      let closestDist = Infinity;
      flatStops.forEach((s, i) => {
        const d = calcDistanceKm(lat, lng, s.lat, s.lng);
        if (d < closestDist) {
          closestDist = d;
          closestIdx = i;
        }
      });
      const chosenIdx = closestDist <= 2.5
        ? closestIdx
        : Math.max(Number(trip.currentStopIndex || 0), closestIdx);
      const boundedIdx = Math.min(flatStops.length - 1, Math.max(0, chosenIdx));
      const activeStop = flatStops[boundedIdx];
      const nextStop = boundedIdx + 1 < flatStops.length ? flatStops[boundedIdx + 1] : null;
      const distNext = nextStop ? Math.round(calcDistanceKm(lat, lng, nextStop.lat, nextStop.lng) * 100) / 100 : 0;
      const progressPercent = Math.round(((boundedIdx + 1) * 100) / flatStops.length);

      setGpsTelemetry({
        currentStopIndex: boundedIdx,
        activeStop,
        nextStop,
        distanceToActiveKm: Math.round(closestDist * 100) / 100,
        distanceToNextKm: distNext,
        withinStopRadius: closestDist <= 2.5,
        progressPercent
      });
      setTrip(prev => prev ? { ...prev, currentStopIndex: boundedIdx, lastKnownLat: lat, lastKnownLng: lng } : prev);
      if (activeStop) setFocusedStop(activeStop);
    }
  }, [trip, flatStops]);

  // Activate navigator.geolocation.watchPosition when trip status === 'ACTIVE'
  useEffect(() => {
    if (!trip || String(trip.status || '').toUpperCase() !== 'ACTIVE') {
      setGpsStatus('idle');
      return;
    }

    if (typeof navigator === 'undefined' || !navigator.geolocation) {
      setGpsStatus('unsupported');
      return;
    }

    setGpsStatus('watching');
    const watchId = navigator.geolocation.watchPosition(
      (pos) => {
        const now = Date.now();
        if (now - lastGpsSyncRef.current < 4000) return;
        lastGpsSyncRef.current = now;
        syncLiveCoordinates(pos.coords.latitude, pos.coords.longitude, false);
      },
      () => {
        setGpsStatus(prev => (prev === 'simulated' ? 'simulated' : 'denied'));
      },
      { enableHighAccuracy: true, maximumAge: 5000, timeout: 10000 }
    );

    return () => {
      navigator.geolocation.clearWatch(watchId);
    };
  }, [trip?.id, trip?.status, syncLiveCoordinates]);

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

  // Combined Swap / Add Alternatives
  const swapOptions = useMemo(() => {
    const modalType = swapTarget ? swapTarget.stop.type : addStopDay ? 'place' : null;
    if (!modalType || !trip) return [];
    if (remoteAlternatives?.length > 0) return remoteAlternatives;
    // Samples aren't real listings, so they never go into a trip saved to an account.
    if (Number.isFinite(Number(trip.id ?? NaN))) return [];
    const usedIds = [];
    (trip.days || []).forEach(d => {
      (d.stops || []).forEach(s => usedIds.push(s.id));
    });
    return getAlternativeStops(trip.destination, modalType, usedIds);
  }, [swapTarget, addStopDay, trip, remoteAlternatives]);

  // ==========================================================================
  // CORE: AUTO-RECALCULATE DIJKSTRA ROUTE + BEHAVIOR MONITOR SYNC
  // ==========================================================================
  const syncCustomizeAndRecalculate = async (updatedTrip, explicitEvents = [], customToast = null) => {
    const locallyRecalc = recalculateTripTotals(updatedTrip, true);
    setTrip(locallyRecalc);

    const numericId = Number(updatedTrip?.id);
    if (!Number.isFinite(numericId)) {
      if (customToast) showToast(customToast);
      return;
    }

    setIsRecalculating(true);
    try {
      const payload = serializeUiTripForBackend(locallyRecalc);
      if (explicitEvents.length > 0) payload.events = explicitEvents;
      const res = await tripAPI.customizeTrip(numericId, payload);
      if (res?.data?.success && res.data.data) {
        const synced = recalculateTripTotals(normalizeServerTripToUi(res.data.data, locallyRecalc), false);
        setTrip(synced);
        const learnedNotes = toArray(res.data.learnedInsights?.learnedNotes);
        if (learnedNotes.length > 0) {
          showToast(learnedNotes[0]);
          return;
        }
      }
      if (customToast) showToast(customToast);
    } catch (err) {
      console.warn('Customize sync skipped:', err?.message || err);
      if (customToast) showToast(customToast);
    } finally {
      setIsRecalculating(false);
    }
  };

  // ==========================================================================
  // LIFECYCLE & CUSTOMIZATION HANDLERS
  // ==========================================================================
  const handleSaveTitle = async () => {
    const trimmed = titleDraft.trim();
    if (trimmed) {
      setTrip(prev => prev ? { ...prev, tripTitle: trimmed } : prev);
      const numericId = Number(trip?.id);
      if (Number.isFinite(numericId)) {
        tripAPI.renameTrip(numericId, trimmed).catch(() => {});
      }
      showToast('Trip renamed & saved');
    }
    setIsEditingTitle(false);
  };

  const handleStartTrip = async () => {
    if (!trip) return;
    let activeTrip = trip;
    let numericId = Number(activeTrip.id);

    if (!Number.isFinite(numericId)) {
      try {
        const saveRes = await tripAPI.saveTrip(serializeUiTripForBackend(activeTrip));
        if (saveRes?.data?.data) {
          activeTrip = normalizeServerTripToUi(saveRes.data.data, activeTrip);
          numericId = Number(activeTrip.id);
        }
      } catch {
        // Proceed in local GPS mode
      }
    }

    if (Number.isFinite(numericId)) {
      try {
        const res = await tripAPI.startTrip(numericId);
        if (res?.data?.data) {
          activeTrip = normalizeServerTripToUi(res.data.data, activeTrip);
        }
      } catch {
        // Fallback to local status update
      }
    }

    setTrip(recalculateTripTotals({
      ...activeTrip,
      status: 'ACTIVE',
      currentStopIndex: 0,
      startedAt: new Date().toISOString()
    }, false));
    showToast('Live GPS Trip Mode activated!');
  };

  const handleCompleteTrip = async () => {
    if (!trip) return;
    const numericId = Number(trip.id);
    if (Number.isFinite(numericId)) {
      tripAPI.completeTrip(numericId).catch(() => {});
    }
    setTrip(prev => prev ? { ...prev, status: 'COMPLETED', completedAt: new Date().toISOString() } : prev);
    setGpsStatus('idle');
    showToast('Trip completed & archived to Past Trips!');
  };

  const handleReorderDayStops = (dayNumber, newStops) => {
    const nextTrip = {
      ...trip,
      days: trip.days.map(d =>
        d.dayNumber === dayNumber ? { ...d, stops: newStops } : d
      )
    };
    setTrip(recalculateTripTotals(nextTrip, false));
  };

  const handleMoveStop = (dayNumber, index, direction) => {
    const nextTrip = {
      ...trip,
      days: trip.days.map(d => {
        if (d.dayNumber !== dayNumber) return d;
        const targetIdx = index + direction;
        if (targetIdx < 0 || targetIdx >= d.stops.length) return d;
        const copy = [...d.stops];
        const [moved] = copy.splice(index, 1);
        copy.splice(targetIdx, 0, moved);
        return { ...d, stops: copy };
      })
    };
    setTrip(recalculateTripTotals(nextTrip, false));
  };

  const handleDeleteStop = (dayNumber, stopUid) => {
    const targetDay = (trip?.days || []).find(d => d.dayNumber === dayNumber);
    const removedStop = (targetDay?.stops || []).find(s => s.uid === stopUid);

    const nextTrip = {
      ...trip,
      days: trip.days.map(d =>
        d.dayNumber === dayNumber
          ? { ...d, stops: d.stops.filter(s => s.uid !== stopUid) }
          : d
      )
    };

    const events = removedStop ? [{
      eventType: 'PLACE_REMOVE',
      previousItem: removedStop
    }] : [];

    syncCustomizeAndRecalculate(nextTrip, events, 'Stop removed & Dijkstra route recalculated');
  };

  const handleSaveNote = (dayNumber, stopUid) => {
    setTrip(prev => recalculateTripTotals({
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
    }, false));
    setEditingNoteUid(null);
    showToast('Personal note saved');
  };

  // Saved trips show the new cost and route first; nothing changes until Apply.
  const changePreview = useTripChangePreview({
    onApplied: (serverTrip) => {
      setTrip(prev => recalculateTripTotals(normalizeServerTripToUi(serverTrip, prev), false));
      showToast('Trip updated');
    }
  });

  const handleApplySwap = async (replacement) => {
    if (!swapTarget) return;
    const { dayNumber, stop } = swapTarget;
    setSwapTarget(null);
    if (await changePreview.start(trip, { dayNumber, stop, replacement })) return;
    const newStop = {
      ...replacement,
      uid: `${replacement.id}_swap_${Date.now()}`,
      dayNumber,
      cost: replacement.type === 'hotel' ? (replacement.pricePerNight ?? replacement.cost) : replacement.cost,
      pricePerNight: replacement.type === 'hotel' ? (replacement.pricePerNight ?? replacement.cost) : undefined,
      userNote: stop.userNote || ''
    };

    const nextTrip = {
      ...trip,
      days: trip.days.map(d => {
        if (d.dayNumber !== dayNumber) return d;
        return {
          ...d,
          stops: d.stops.map(s => (s.uid === stop.uid ? newStop : s))
        };
      })
    };

    const eventType = stop.type === 'hotel' ? 'HOTEL_SWAP' : 'PLACE_SWAP';
    syncCustomizeAndRecalculate(
      nextTrip,
      [{ eventType, previousItem: stop, newItem: newStop }],
      `Swapped to ${replacement.name} & updated Dijkstra route`
    );
  };

  const handleAddStopToDay = async (newPlace) => {
    if (!addStopDay) return;
    const dayNumber = addStopDay;
    setAddStopDay(null);
    if (await changePreview.start(trip, { dayNumber, replacement: newPlace })) return;
    const addedStop = {
      ...newPlace,
      type: 'place',
      uid: `${newPlace.id}_add_${Date.now()}`,
      dayNumber,
      cost: Number(newPlace.cost ?? 0),
      userNote: ''
    };

    const nextTrip = {
      ...trip,
      days: trip.days.map(d =>
        d.dayNumber === dayNumber
          ? { ...d, stops: [addedStop, ...(d.stops || [])] }
          : d
      )
    };

    syncCustomizeAndRecalculate(
      nextTrip,
      [{ eventType: 'PLACE_ADD', newItem: addedStop }],
      `Added ${newPlace.name} & recalculated shortest path`
    );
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
        accommodationDescription: extendPrefs.accommodationDescription || extendPrefs.description,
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

        const extendedTrip = recalculateTripTotals({
          ...trip,
          budget: Number(trip.budget || 0) + Number(extendPrefs.budget || 0),
          weatherSummary: res.data.weatherSummary || trip.weatherSummary,
          days: [...(trip.days || []), ...mappedDays],
          vibes: Array.from(new Set([...(trip.vibes || []), ...(extendPrefs.vibes || [])]))
        }, true);

        setTrip(extendedTrip);
        setIsExtending(false);
        setIsExtendOpen(false);
        setActiveDayFilter('all');
        showToast(`Added ${mappedDays.length} Dijkstra-routed day(s) to ${trip.destination}!`);
        return;
      }
    } catch (err) {
      await minDelay;
      console.warn('Extend API fallback engaged:', err?.message || err);
    }

    const { addedDays, addedBudget, extensionSummary } = generateExtensionDays(trip, extendPrefs);
    setTrip(prev => recalculateTripTotals({
      ...prev,
      budget: Number(prev.budget || 0) + Number(addedBudget || 0),
      days: [...(prev.days || []), ...addedDays],
      vibes: Array.from(new Set([...(prev.vibes || []), ...(extendPrefs.vibes || [])]))
    }, true));

    setIsExtending(false);
    setIsExtendOpen(false);
    setActiveDayFilter('all');
    showToast(extensionSummary);
  };

  const handleSaveCloudTrip = async () => {
    try {
      const res = await tripAPI.saveTrip(serializeUiTripForBackend(trip));
      if (res?.data?.tripId) {
        setTrip(prev => ({
          ...prev,
          id: res.data.tripId
        }));
        showToast('Trip synced to your Aurelia cloud account!');
        return res.data.tripId;
      }
    } catch {
      showToast('Saved locally (login to sync across devices)');
    }
    return null;
  };

  // Always saves first, so the link shows what is on screen.
  const sharing = useTripSharing(handleSaveCloudTrip, showToast);

  // ==========================================================================
  // EMPTY STATE
  // ==========================================================================
  if (!trip) {
    return (
      <div className="w-full h-full flex items-center justify-center p-6 bg-slate-50 dark:bg-slate-950">
        <motion.div
          initial={{ opacity: 0, y: 16 }}
          animate={{ opacity: 1, y: 0 }}
          className="max-w-md w-full bg-white/90 dark:bg-slate-900/90 backdrop-blur-xl border border-slate-200 dark:border-slate-800 rounded-3xl p-8 shadow-2xl text-center space-y-5"
        >
          <div className="w-16 h-16 mx-auto rounded-2xl bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-400 flex items-center justify-center">
            <Compass size={30} strokeWidth={1.75} />
          </div>
          <div className="space-y-2">
            <h1 className="font-serif text-2xl font-semibold text-slate-900 dark:text-white">
              No Active Trip Selected
            </h1>
            <p className="text-xs text-slate-600 dark:text-slate-400 leading-relaxed">
              Open the Smart Trip Planner to assemble a curated Sri Lankan itinerary, then confirm it to customize stops, track GPS live, and manage stays here.
            </p>
          </div>
          <button
            type="button"
            onClick={() => navigate('/travel-plan')}
            className="w-full py-3 px-5 rounded-full bg-blue-600 hover:bg-blue-700 text-white text-xs font-semibold shadow-sm flex items-center justify-center gap-2 transition cursor-pointer"
          >
            <Compass size={15} strokeWidth={1.75} />
            <span>Open Smart Trip Planner</span>
          </button>
        </motion.div>
      </div>
    );
  }

  const isTripActive = String(trip.status || '').toUpperCase() === 'ACTIVE';
  const isTripCompleted = String(trip.status || '').toUpperCase() === 'COMPLETED';
  const currentStopIdx = Number(gpsTelemetry?.currentStopIndex ?? trip.currentStopIndex ?? 0);
  const activeGpsStop = gpsTelemetry?.activeStop || flatStops[currentStopIdx] || null;
  const nextGpsStop = gpsTelemetry?.nextStop || flatStops[currentStopIdx + 1] || null;
  const progressPct = gpsTelemetry?.progressPercent ?? (flatStops.length > 0 ? Math.round(((currentStopIdx + 1) * 100) / flatStops.length) : 0);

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
      {/* TOP BAR: NAVIGATION, INLINE RENAME, START/COMPLETE TRIP & EXTEND     */}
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
              <div className="flex items-center gap-2 flex-wrap">
                <button
                  type="button"
                  onClick={() => {
                    setTitleDraft(trip.tripTitle || '');
                    setIsEditingTitle(true);
                  }}
                  className="text-left group inline-flex items-center gap-1.5 cursor-pointer"
                  title="Click to rename trip"
                >
                  <h1 className="text-base md:text-lg font-black text-slate-900 dark:text-white truncate group-hover:text-blue-600 dark:group-hover:text-blue-400 transition">
                    {trip.tripTitle}
                  </h1>
                  <Edit3 size={13} className="text-slate-400 group-hover:text-blue-600 dark:group-hover:text-blue-400 flex-shrink-0" />
                </button>

                {isTripActive && (
                  <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30 text-[10px] font-extrabold uppercase tracking-wide">
                    <span className="w-1.5 h-1.5 rounded-full bg-emerald-500 animate-ping" />
                    Live Active
                  </span>
                )}
                {isTripCompleted && (
                  <span className="px-2 py-0.5 rounded-full bg-slate-200 dark:bg-slate-800 text-slate-600 dark:text-slate-300 text-[10px] font-extrabold uppercase">
                    Completed
                  </span>
                )}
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
              <span className="inline-flex items-center gap-1 text-blue-600 dark:text-blue-400 font-semibold tabular-nums">
                <Route size={11} strokeWidth={1.75} />
                {trip.totalRouteDistanceKm || 0} km ({trip.totalDriveMinutes || 0}m)
              </span>
              <span>•</span>
              <span className="inline-flex items-center gap-1">
                {trip.hasVehicle ? <Car size={11} strokeWidth={1.75} /> : <Bus size={11} strokeWidth={1.75} />}
                {trip.hasVehicle ? 'Own Vehicle' : 'Local Transport'}
              </span>
              {trip.weatherSummary && (
                <>
                  <span>•</span>
                  <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-blue-50 dark:bg-blue-950/60 text-blue-700 dark:text-blue-300 border border-blue-200/70 dark:border-blue-800/60 tabular-nums">
                    <CloudSun size={11} strokeWidth={1.75} />
                    {trip.weatherSummary.condition} ({trip.weatherSummary.tempMaxC}°C)
                  </span>
                </>
              )}
            </div>
          </div>
        </div>

        {/* Right Header Actions */}
        <div className="flex items-center gap-2 flex-wrap flex-shrink-0">
          {!isTripActive ? (
            <button
              type="button"
              onClick={handleStartTrip}
              className="px-3.5 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-bold shadow-md shadow-emerald-600/20 flex items-center gap-1.5 transition cursor-pointer"
            >
              <Play size={13} fill="currentColor" />
              <span>Start Trip (Live GPS)</span>
            </button>
          ) : (
            <button
              type="button"
              onClick={handleCompleteTrip}
              className="px-3.5 py-2 rounded-xl bg-slate-900 dark:bg-emerald-600 hover:opacity-90 text-white text-xs font-bold shadow-md flex items-center gap-1.5 transition cursor-pointer"
            >
              <Flag size={13} />
              <span>Complete Trip</span>
            </button>
          )}

          <button
            type="button"
            onClick={handleSaveCloudTrip}
            className="px-3 py-2 rounded-xl bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200 text-xs font-bold hover:border-blue-400 transition cursor-pointer"
          >
            Save Trip
          </button>
          <button
            type="button"
            onClick={sharing.open}
            className="px-3 py-2 rounded-xl bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200 text-xs font-bold hover:border-blue-400 transition cursor-pointer"
          >
            Share
          </button>
          <button
            type="button"
            onClick={() => setIsExtendOpen(true)}
            className="px-4 py-2 rounded-full bg-blue-600 hover:bg-blue-700 text-white text-xs font-semibold shadow-sm flex items-center gap-1.5 transition cursor-pointer"
          >
            <Plus size={14} strokeWidth={1.75} />
            <span>Extend Trip</span>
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

          {/* LIVE GPS TRIP TRACKER CARD (Visible when ACTIVE) */}
          {isTripActive && (
            <motion.div
              initial={{ opacity: 0, y: -10 }}
              animate={{ opacity: 1, y: 0 }}
              className="p-4 rounded-2xl bg-blue-50/80 dark:bg-blue-950/30 border border-blue-200 dark:border-blue-800/70 shadow-sm space-y-3"
            >
              <div className="flex items-center justify-between gap-2 flex-wrap">
                <div className="flex items-center gap-2.5">
                  <div className="w-8 h-8 rounded-xl bg-blue-600 text-white flex items-center justify-center shadow-sm">
                    <Radio size={16} strokeWidth={1.75} className={gpsStatus === 'watching' ? 'animate-pulse' : ''} />
                  </div>
                  <div>
                    <span className="text-[10px] font-semibold uppercase tracking-wider text-blue-700 dark:text-blue-300 block">
                      Live Trip in Progress · {gpsStatus === 'simulated' ? 'Demo GPS Mode' : gpsStatus === 'denied' ? 'Location Permission Denied' : 'GPS Active'}
                    </span>
                    <h3 className="text-sm font-semibold text-slate-900 dark:text-white">
                      {activeGpsStop ? `Current Stop: ${activeGpsStop.name}` : 'Tracking route progress...'}
                    </h3>
                  </div>
                </div>
                <span className="px-2.5 py-1 rounded-full bg-white dark:bg-slate-800 border border-blue-200 dark:border-blue-700 text-xs font-semibold text-blue-700 dark:text-blue-300 tabular-nums">
                  {progressPct}% Complete
                </span>
              </div>

              <div className="w-full h-2 rounded-full bg-white dark:bg-slate-800 overflow-hidden">
                <div
                  className="h-full bg-blue-600 transition-all duration-500"
                  style={{ width: `${progressPct}%` }}
                />
              </div>

              <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-700 dark:text-slate-300">
                <span>
                  {nextGpsStop
                    ? `Next Stop: ${nextGpsStop.name}${gpsTelemetry?.distanceToNextKm ? ` (${gpsTelemetry.distanceToNextKm} km away)` : ''}`
                    : 'Final stop on your itinerary.'}
                </span>
                <button
                  type="button"
                  onClick={() => setShowDemoGps(prev => !prev)}
                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-white dark:bg-slate-800 border border-blue-200 dark:border-slate-700 text-[11px] font-semibold text-blue-700 dark:text-blue-300 cursor-pointer"
                >
                  <Navigation size={11} strokeWidth={1.75} />
                  <span>Simulate GPS Stop</span>
                  {showDemoGps ? <ChevronUp size={12} /> : <ChevronDown size={12} />}
                </button>
              </div>

              {showDemoGps && (
                <div className="pt-2 border-t border-blue-200/70 dark:border-blue-800/50 space-y-2">
                  <p className="text-[11px] text-slate-600 dark:text-slate-400">
                    Select any stop below to jump simulated GPS coordinates nearby:
                  </p>
                  <div className="flex flex-wrap gap-1.5">
                    {flatStops.map((st, idx) => (
                      <button
                        key={st.flatKey}
                        type="button"
                        onClick={() => syncLiveCoordinates(st.lat, st.lng, true)}
                        className={`px-2.5 py-1 rounded-lg text-[11px] font-semibold border transition cursor-pointer ${
                          idx === currentStopIdx
                            ? 'bg-blue-600 text-white border-blue-600'
                            : 'bg-white dark:bg-slate-800 text-slate-700 dark:text-slate-200 border-slate-200 dark:border-slate-700 hover:border-blue-400'
                        }`}
                      >
                        #{idx + 1} {st.name}
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </motion.div>
          )}

          {/* Live Budget Health Card */}
          <div className="p-4 rounded-2xl bg-white/90 dark:bg-slate-900/90 backdrop-blur-md border border-slate-200/80 dark:border-slate-800 shadow-sm space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <div className="flex items-center gap-2">
                  <span className="text-[11px] font-black uppercase tracking-wider text-slate-400">
                    Live Budget &amp; Dijkstra Telemetry
                  </span>
                  {isRecalculating && (
                    <span className="text-[10px] font-bold text-blue-600 dark:text-blue-400 animate-pulse">
                      Recalculating route...
                    </span>
                  )}
                </div>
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
              <span>Transport: <strong>${trip.transportEstimate || 0}</strong></span>
              <span>Shortest Route: <strong>{trip.totalRouteDistanceKm || 0} km</strong></span>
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

          {/* Day Sections + Dijkstra Leg Connectors + Drag-and-Drop Stop Cards */}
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
                      {day.dayRouteDistanceKm ? ` · ${day.dayRouteDistanceKm} km (${day.dayDriveMinutes || 0} min drive)` : ''}
                    </span>
                    <h2 className="text-sm font-black text-slate-900 dark:text-white">
                      {day.title || day.theme}
                    </h2>
                  </div>
                  <span className="text-[11px] font-bold text-slate-400">
                    {day.stops?.length || 0} stops
                  </span>
                </div>

                {(!day.stops || day.stops.length === 0) ? (
                  <p className="text-xs text-slate-400 italic py-4 text-center">
                    All stops removed from Day {day.dayNumber}. Add a stop below to recalculate your route.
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
                      const flatMatch = flatStops.find(fs => fs.flatKey === key);
                      const globalIdx = flatMatch ? flatMatch.globalIndex : -1;
                      const isHere = isTripActive && globalIdx === currentStopIdx;
                      const isDone = isTripActive && globalIdx >= 0 && globalIdx < currentStopIdx;

                      return (
                        <React.Fragment key={key}>
                          {/* Dijkstra Leg Distance & Drive Time Connector */}
                          {stop.distanceFromPrevKm !== null && stop.distanceFromPrevKm !== undefined && (
                            <div className="flex items-center gap-2 px-3 py-1 text-[11px] text-slate-500 dark:text-slate-400">
                              <div className="w-0.5 h-3 bg-blue-200 dark:bg-blue-800 ml-3" />
                              <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full bg-blue-50/90 dark:bg-blue-950/50 border border-blue-200/60 dark:border-blue-800/50 text-blue-700 dark:text-blue-300 font-semibold tabular-nums">
                                <Route size={11} strokeWidth={1.75} />
                                {stop.distanceFromPrevKm} km · {stop.estimatedDriveMinutes || 0} min drive
                              </span>
                            </div>
                          )}

                          <Reorder.Item
                            value={stop}
                            className={`group rounded-xl bg-white dark:bg-slate-800/90 border p-3 shadow-2xs hover:shadow-md transition ${
                              isHere
                                ? 'border-blue-600 ring-2 ring-blue-500/25'
                                : isDone
                                  ? 'border-blue-200 dark:border-blue-900/60 opacity-85'
                                  : 'border-slate-200/80 dark:border-slate-700/80'
                            }`}
                          >
                            <div className="flex items-start gap-3">
                              <div className="flex flex-col items-center gap-1.5 pt-0.5 flex-shrink-0">
                                <GripVertical size={14} className="text-slate-300 dark:text-slate-600 cursor-grab active:cursor-grabbing" />
                                <span
                                  className={`w-7 h-7 rounded-full text-white text-xs font-bold flex items-center justify-center shadow-xs ${
                                    isHotel
                                      ? 'bg-blue-600'
                                      : 'bg-slate-900 dark:bg-slate-700'
                                  }`}
                                >
                                  {isHotel ? <BedDouble size={13} strokeWidth={1.75} /> : seqNum}
                                </span>
                              </div>

                              {stop.image && (
                                <img
                                  src={stop.image}
                                  alt={stop.name}
                                  onClick={() => setFocusedStop(stop)}
                                  className="w-16 h-16 rounded-xl object-cover flex-shrink-0 cursor-pointer border border-slate-200/60 dark:border-slate-700"
                                />
                              )}

                              <div className="flex-1 min-w-0">
                                <div className="flex items-start justify-between gap-2">
                                  <div className="min-w-0">
                                    {isHere && (
                                      <span className="inline-flex items-center gap-1 px-2 py-0.5 mb-1 rounded-md bg-blue-600 text-white text-[10px] font-bold uppercase">
                                        <MapPin size={10} strokeWidth={2} />
                                        Current Stop
                                      </span>
                                    )}
                                    {isDone && (
                                      <span className="inline-flex items-center gap-1 px-2 py-0.5 mb-1 rounded-md bg-blue-50 dark:bg-blue-950 text-blue-700 dark:text-blue-300 text-[10px] font-semibold uppercase">
                                        <Check size={10} strokeWidth={2} />
                                        Visited
                                      </span>
                                    )}
                                    <button
                                      type="button"
                                      onClick={() => {
                                        setFocusedStop({ ...stop, dayNumber: day.dayNumber });
                                        if (window.innerWidth < 1024) setMobileTab('map');
                                      }}
                                      className="block text-left cursor-pointer group-hover:text-blue-600 dark:group-hover:text-blue-400 transition"
                                    >
                                      <h3 className="text-xs md:text-sm font-bold text-slate-900 dark:text-white leading-snug">
                                        {stop.name}
                                      </h3>
                                    </button>
                                  </div>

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
                                    className={`px-2 py-0.5 rounded-md font-semibold text-[10px] ${
                                      isHotel
                                        ? 'bg-blue-50 dark:bg-blue-950/60 text-blue-700 dark:text-blue-300'
                                        : 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300'
                                    }`}
                                  >
                                    {isHotel ? `${stop.tier || 'Stay'}${stop.starRating ? ` · ${stop.starRating}★` : ''}` : stop.category}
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

                                {isHotel && stop.matchReason && (
                                  <p className="mt-1.5 text-[11px] text-blue-700 dark:text-blue-300 bg-blue-50/70 dark:bg-blue-950/40 px-2.5 py-1 rounded-lg inline-flex items-center gap-1">
                                    <Compass size={11} strokeWidth={1.75} />
                                    <span>{stop.matchReason}</span>
                                  </p>
                                )}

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
                                    <span>{isHotel ? 'Swap Hotel' : 'Swap Stop'}</span>
                                  </button>

                                  <button
                                    type="button"
                                    onClick={() => setFocusedStop({ ...stop, dayNumber: day.dayNumber })}
                                    className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-blue-50 dark:bg-blue-950/60 text-blue-700 dark:text-blue-300 hover:bg-blue-100 text-[11px] font-semibold cursor-pointer"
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
                        </React.Fragment>
                      );
                    })}
                  </Reorder.Group>
                )}

                <button
                  type="button"
                  onClick={() => setAddStopDay(day.dayNumber)}
                  className="w-full py-2 rounded-xl border border-dashed border-slate-300 dark:border-slate-700 text-xs font-bold text-slate-600 dark:text-slate-300 hover:border-blue-500 hover:text-blue-600 dark:hover:text-blue-400 flex items-center justify-center gap-1.5 transition cursor-pointer"
                >
                  <Plus size={14} />
                  <span>Add Stop to Day {day.dayNumber} (Auto-recalculates shortest path)</span>
                </button>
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

        {/* EXTEND TRIP OVERLAY DRAWER */}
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
                    vibes: trip.vibes,
                    accommodationDescription: trip.accommodationDescription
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
      {/* SWAP HOTEL / PLACE & ADD STOP MODAL                                  */}
      {/* ==================================================================== */}
      <AnimatePresence>
        {(swapTarget || addStopDay !== null) && (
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
              className="w-full max-w-lg bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 rounded-2xl shadow-2xl overflow-hidden"
            >
              <div className="px-5 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
                <div>
                  <span className="text-[10px] font-black uppercase tracking-wider text-blue-600 dark:text-blue-400">
                    {addStopDay !== null
                      ? `Add Stop to Day ${addStopDay}`
                      : `Swap ${swapTarget?.stop.type === 'hotel' ? 'Accommodation (Learns Your Tier Preference)' : 'Visiting Place (Learns Your Vibe)'}`}
                  </span>
                  <h3 className="text-sm font-black text-slate-900 dark:text-white">
                    {addStopDay !== null ? `Places in and around ${trip.destination}` : `Replacing: ${swapTarget?.stop.name}`}
                  </h3>
                </div>
                <button
                  type="button"
                  onClick={() => { setSwapTarget(null); setAddStopDay(null); }}
                  className="p-1.5 rounded-lg bg-slate-100 dark:bg-slate-800 text-slate-500 cursor-pointer"
                >
                  <X size={15} />
                </button>
              </div>

              <div className="p-4 space-y-2.5 max-h-[65vh] overflow-y-auto">
                {!loadingAlternatives && remoteAlternatives !== null && swapOptions.length === 0 && (
                  <p className="py-6 text-center text-sm text-slate-600 dark:text-slate-300">
                    No other suggestions are available right now.
                  </p>
                )}
                {loadingAlternatives || remoteAlternatives === null ? (
                  <div className="grid grid-cols-1 gap-3">
                    <SkeletonCard />
                    <SkeletonCard />
                  </div>
                ) : swapOptions.map(alt => {
                  const isHotel = alt.type === 'hotel' || swapTarget?.stop.type === 'hotel';
                  const altCost = Number(isHotel ? (alt.pricePerNight ?? alt.cost ?? 0) : (alt.cost ?? 0));
                  const oldCost = Number(swapTarget?.stop?.pricePerNight ?? swapTarget?.stop?.cost ?? 0);
                  const delta = swapTarget ? Math.round(altCost - oldCost) : null;

                  return (
                    <button
                      key={alt.id}
                      type="button"
                      onClick={() => (addStopDay !== null ? handleAddStopToDay(alt) : handleApplySwap(alt))}
                      className="w-full p-3 rounded-xl border border-slate-200 dark:border-slate-700 hover:border-blue-500 bg-slate-50/70 dark:bg-slate-800/70 flex items-start gap-3 text-left transition cursor-pointer"
                    >
                      {alt.image && (
                        <img
                          src={alt.image}
                          alt={alt.name}
                          className="w-16 h-16 rounded-lg object-cover flex-shrink-0"
                        />
                      )}
                      <div className="flex-1 min-w-0">
                        <div className="flex items-start justify-between gap-2">
                          <h4 className="text-xs font-bold text-slate-900 dark:text-white truncate">
                            {alt.name}
                          </h4>
                          {delta !== null && delta !== 0 && (
                            <span className={`text-[10px] font-extrabold px-2 py-0.5 rounded-full flex-shrink-0 ${
                              delta > 0
                                ? 'bg-amber-50 dark:bg-amber-950/60 text-amber-700 dark:text-amber-300'
                                : 'bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300'
                            }`}>
                              {delta > 0 ? `+$${delta}` : `-$${Math.abs(delta)}`}
                            </span>
                          )}
                        </div>
                        <p className="text-[11px] text-slate-500 dark:text-slate-400">
                          {isHotel ? (alt.address || trip.destination) : alt.category}
                          {alt.otherCity && <strong className="text-amber-700 dark:text-amber-300"> · In {alt.otherCity}, not {trip.destination}</strong>}
                        </p>
                        {isHotel && Array.isArray(alt.amenities) && alt.amenities.length > 0 && (
                          <div className="flex flex-wrap gap-1 mt-1">
                            {alt.amenities.slice(0, 3).map(am => (
                              <span key={am} className="text-[10px] px-1.5 py-0.5 rounded bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 text-slate-600 dark:text-slate-300">
                                {am}
                              </span>
                            ))}
                          </div>
                        )}
                        <div className="flex items-center gap-3 mt-1.5 text-[11px] font-bold">
                          <span className="text-emerald-600 dark:text-emerald-400">
                            {isHotel
                              ? `$${altCost}/night`
                              : altCost > 0
                                ? `$${altCost}`
                                : 'Free Entry'}
                          </span>
                          {isHotel && (
                            <span className="px-1.5 py-0.5 rounded bg-blue-50 dark:bg-blue-950/60 text-blue-700 dark:text-blue-300 text-[10px]">
                              {alt.tier || (altCost >= 180 ? 'Luxury' : altCost >= 115 ? 'Mid-Range' : 'Budget')}
                              {alt.starRating ? ` · ${alt.starRating}★` : ''}
                            </span>
                          )}
                          <span className="text-amber-500 inline-flex items-center gap-0.5">
                            <Star size={11} fill="currentColor" />
                            {alt.rating}
                          </span>
                        </div>
                      </div>
                    </button>
                  );
                })}
              </div>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>

      {/* EXTEND TRIP GENERATION ANIMATION OVERLAY */}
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
              <div className="w-16 h-16 mx-auto rounded-2xl bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-400 flex items-center justify-center">
                <Compass size={28} strokeWidth={1.75} className="animate-spin" style={{ animationDuration: '6s' }} />
              </div>

              <div>
                <h3 className="text-xl md:text-2xl font-black text-slate-900 dark:text-white">
                  Extending Your <span className="text-blue-600 dark:text-blue-400">{trip.destination}</span> Trip
                </h3>
                <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
                  Appending consecutive days, new attractions, and Dijkstra shortest-path stops.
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

      {changePreview.state && (
        <TripChangePreview {...changePreview.state} onApply={changePreview.apply} onDismiss={changePreview.dismiss} />
      )}

      <ShareTripModal
        isOpen={sharing.isOpen}
        onClose={sharing.close}
        shareUuid={sharing.shareUuid}
        tripTitle={trip.tripTitle}
        destinationCity={trip.destination}
        onCopiedToast={showToast}
        onStopSharing={sharing.stop}
      />
    </div>
  );
}
