import React, { useState, useMemo, useEffect, useRef } from 'react';
import { motion, AnimatePresence } from 'framer-motion';
import {
  Compass, User, Heart, Users, Baby, CheckCircle2, RotateCcw,
  SlidersHorizontal, ChevronDown, ChevronUp, X, Loader2, MapPin, BedDouble,
  Navigation, Flag, Coffee, Wind, Mountain, Trees, Landmark, Waves, Sun, CloudSun, Route
} from 'lucide-react';
import { useTheme } from '../../context/ThemeContext';
import { MAJOR_START_END_LOCATIONS } from '../../data/sriLankaRegions';

const PARTNER_OPTIONS = [
  { id: 'Solo', label: 'Solo', icon: User },
  { id: 'Couple', label: 'Couple', icon: Heart },
  { id: 'Friends', label: 'Friends', icon: Users },
  { id: 'Family', label: 'Family', icon: Baby }
];

const VIBE_OPTIONS = [
  { id: 'Chill', label: 'Chill', icon: Coffee },
  { id: 'Calm', label: 'Calm', icon: Wind },
  { id: 'Adventure', label: 'Adventure', icon: Mountain },
  { id: 'Nature', label: 'Nature', icon: Trees },
  { id: 'Culture', label: 'Culture', icon: Landmark },
  { id: 'Beach', label: 'Beach', icon: Waves },
  { id: 'Romantic', label: 'Romantic', icon: Sun }
];

const ACTIVE_PILL_CLASS =
  'bg-blue-600 text-white border border-blue-600 shadow-sm font-semibold';
const INACTIVE_PILL_CLASS =
  'bg-slate-50 dark:bg-slate-800/70 text-slate-700 dark:text-slate-300 border border-slate-200 dark:border-slate-700 hover:border-blue-300 dark:hover:border-blue-500 font-medium';

const DEFAULT_CREATE_PREFS = {
  startLocation: 'Colombo',
  endLocation: '',
  budgetInput: '350',
  days: 3,
  partners: 'Couple',
  hasVehicle: true,
  vibes: ['Chill', 'Nature'],
  accommodationDescription: '',
  description: ''
};

const DEFAULT_EXTEND_PREFS = {
  startLocation: 'Colombo',
  endLocation: '',
  budgetInput: '180',
  days: 2,
  partners: 'Couple',
  hasVehicle: true,
  vibes: ['Nature', 'Calm'],
  accommodationDescription: '',
  description: ''
};

/**
 * Searchable Sri Lankan city/district dropdown input.
 */
function SearchableLocationField({
  id,
  label,
  required = false,
  icon: Icon,
  iconColorClass,
  value,
  onChange,
  placeholder,
  helperText,
  error
}) {
  const [isOpen, setIsOpen] = useState(false);
  const wrapperRef = useRef(null);

  const filteredOptions = useMemo(() => {
    const q = (value || '').trim().toLowerCase();
    if (!q) return MAJOR_START_END_LOCATIONS;
    return MAJOR_START_END_LOCATIONS.filter(loc => loc.toLowerCase().includes(q));
  }, [value]);

  useEffect(() => {
    const handleOutside = (e) => {
      if (wrapperRef.current && !wrapperRef.current.contains(e.target)) {
        setIsOpen(false);
      }
    };
    document.addEventListener('mousedown', handleOutside);
    return () => document.removeEventListener('mousedown', handleOutside);
  }, []);

  return (
    <div ref={wrapperRef} className="space-y-1.5 relative">
      <div className="flex items-center justify-between gap-2">
        <label
          htmlFor={id}
          className="text-xs sm:text-sm font-semibold text-slate-800 dark:text-slate-200 flex items-center gap-1.5"
        >
          <Icon size={14} className={iconColorClass} />
          <span>{label}</span>
        </label>
        <span className="text-xs font-medium text-slate-500 dark:text-slate-400">
          {required ? 'Required' : 'Optional'}
        </span>
      </div>

      <div
        className={`flex items-center rounded-xl border bg-white dark:bg-slate-800 px-3 py-2.5 focus-within:ring-2 focus-within:ring-blue-500 transition ${
          error
            ? 'border-red-500 dark:border-red-500'
            : 'border-slate-300 dark:border-slate-700'
        }`}
      >
        <input
          id={id}
          type="text"
          value={value}
          onFocus={() => setIsOpen(true)}
          onChange={(e) => {
            onChange(e.target.value);
            setIsOpen(true);
          }}
          placeholder={placeholder}
          autoComplete="off"
          className="w-full !bg-transparent border-0 p-0 text-sm font-medium text-slate-900 dark:text-white placeholder:text-slate-400 outline-none focus:ring-0"
        />
        {value && (
          <button
            type="button"
            onClick={() => {
              onChange('');
              setIsOpen(true);
            }}
            aria-label={`Clear ${label}`}
            className="p-0.5 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 cursor-pointer ml-1 flex-shrink-0"
          >
            <X size={14} />
          </button>
        )}
        <button
          type="button"
          onClick={() => setIsOpen(prev => !prev)}
          aria-label={`Toggle ${label} suggestions`}
          className="p-0.5 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 cursor-pointer ml-1 flex-shrink-0"
        >
          <ChevronDown size={15} className={`transition-transform ${isOpen ? 'rotate-180' : ''}`} />
        </button>
      </div>

      {helperText && !error && (
        <p className="text-[11px] text-slate-500 dark:text-slate-400">
          {helperText}
        </p>
      )}
      {error && (
        <p className="text-xs text-red-600 dark:text-red-400 font-medium">
          {error}
        </p>
      )}

      {isOpen && filteredOptions.length > 0 && (
        <ul className="absolute left-0 right-0 z-30 mt-1 max-h-44 overflow-y-auto floating-glass-scroll rounded-xl bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700 shadow-xl py-1">
          {filteredOptions.map((loc) => (
            <li key={loc}>
              <button
                type="button"
                onClick={() => {
                  onChange(loc);
                  setIsOpen(false);
                }}
                className="w-full text-left px-3.5 py-2 text-xs font-medium text-slate-700 dark:text-slate-200 hover:bg-blue-50 dark:hover:bg-slate-700 flex items-center gap-2 cursor-pointer"
              >
                <MapPin size={12} className="text-blue-500 flex-shrink-0" />
                <span>{loc}</span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

/**
 * Reusable Floating Glassmorphism Trip Planner Container
 * Supports `mode="create"` (Smart Plan) and `mode="extend"` (Trip Dashboard).
 */
export default function TripPlannerPanel({
  mode = 'create',
  isGenerating = false,
  generatedTrip = null,
  initialPreferences = null,
  learnedProfile = null,
  onGenerate,
  onConfirmTrip,
  onResetTrip,
  onClose,
  className = ''
}) {
  const { theme } = useTheme();
  const isDarkMode = theme === 'dark';
  const isExtend = mode === 'extend';

  const dayOptions = isExtend ? [1, 2, 3] : [1, 2, 3, 4, 5];
  const minBudget = 50;
  const maxSliderBudget = isExtend ? 1000 : 1500;

  const [prefs, setPrefs] = useState(() => {
    const base = isExtend ? DEFAULT_EXTEND_PREFS : DEFAULT_CREATE_PREFS;
    if (!initialPreferences) return base;
    return {
      ...base,
      ...initialPreferences,
      accommodationDescription:
        initialPreferences.accommodationDescription ||
        initialPreferences.description ||
        base.accommodationDescription,
      budgetInput:
        initialPreferences.budget !== undefined
          ? String(initialPreferences.budget)
          : base.budgetInput
    };
  });

  const [ignorePersonalization, setIgnorePersonalization] = useState(false);
  const [startError, setStartError] = useState('');
  const [budgetError, setBudgetError] = useState('');
  const [showFormWhenRevealed, setShowFormWhenRevealed] = useState(false);

  useEffect(() => {
    if (isExtend && initialPreferences) {
      setPrefs(prev => ({
        ...prev,
        partners: initialPreferences.partners || prev.partners,
        hasVehicle: initialPreferences.hasVehicle ?? prev.hasVehicle,
        vibes:
          Array.isArray(initialPreferences.vibes) && initialPreferences.vibes.length > 0
            ? initialPreferences.vibes
            : prev.vibes
      }));
    }
  }, [isExtend, initialPreferences]);

  useEffect(() => {
    if (generatedTrip) {
      setShowFormWhenRevealed(false);
    }
  }, [generatedTrip]);

  const handleBudgetInputChange = (raw) => {
    const cleaned = raw.replace(/^0+(?=\d)/, '');
    setPrefs(prev => ({ ...prev, budgetInput: cleaned }));
    if (budgetError) setBudgetError('');
  };

  const handleBudgetSliderChange = (val) => {
    setPrefs(prev => ({ ...prev, budgetInput: String(val) }));
    if (budgetError) setBudgetError('');
  };

  const handleToggleVibe = (vibeId) => {
    setPrefs(prev => {
      const current = prev.vibes || [];
      if (current.includes(vibeId)) {
        if (current.length === 1) return prev;
        return { ...prev, vibes: current.filter(v => v !== vibeId) };
      }
      if (current.length >= 2) {
        return { ...prev, vibes: [current[1], vibeId] };
      }
      return { ...prev, vibes: [...current, vibeId] };
    });
  };

  const handleReset = () => {
    setPrefs(DEFAULT_CREATE_PREFS);
    setStartError('');
    setBudgetError('');
    setShowFormWhenRevealed(false);
    if (onResetTrip) onResetTrip();
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    if (!onGenerate || isGenerating) return;

    const cleanStart = (prefs.startLocation || '').trim();
    if (!isExtend && !cleanStart) {
      setStartError('Please select or enter a starting city in Sri Lanka');
      return;
    }

    const rawTrimmed = String(prefs.budgetInput ?? '').trim();
    const parsedBudget = Number(rawTrimmed);

    if (rawTrimmed === '' || Number.isNaN(parsedBudget) || parsedBudget < 50 || parsedBudget > 5000) {
      setBudgetError('Please enter a budget between $50 and $5,000');
      return;
    }

    setStartError('');
    setBudgetError('');

    const effectiveStart = cleanStart || 'Colombo';
    const cleanEnd = (prefs.endLocation || '').trim();
    const effectiveEndLocation = cleanEnd || effectiveStart;

    const accomDesc = (prefs.accommodationDescription || prefs.description || '').trim();
    onGenerate({
      startLocation: effectiveStart,
      endLocation: effectiveEndLocation,
      budget: Math.round(parsedBudget),
      extraBudget: Math.round(parsedBudget),
      days: Number(prefs.days) || (isExtend ? 2 : 3),
      extraDays: Number(prefs.days) || 2,
      partners: prefs.partners,
      hasVehicle: Boolean(prefs.hasVehicle),
      vibes: prefs.vibes,
      accommodationDescription: accomDesc,
      description: accomDesc,
      ignorePersonalization
    });
  };

  const tripSummaryStats = useMemo(() => {
    if (!generatedTrip || !Array.isArray(generatedTrip.days)) return null;
    let placesCount = 0;
    const uniqueHotels = new Set();
    generatedTrip.days.forEach(d => {
      (d.stops || []).forEach(s => {
        if (s.type === 'hotel') uniqueHotels.add(s.name);
        else placesCount += 1;
      });
    });
    return {
      placesCount,
      hotelsCount: uniqueHotels.size || generatedTrip.days.length
    };
  }, [generatedTrip]);

  const numericBudget = Number(prefs.budgetInput);
  const safeBudgetForMath = Number.isFinite(numericBudget) && numericBudget > 0 ? numericBudget : 0;
  const clampedSliderVal = Math.min(maxSliderBudget, Math.max(minBudget, safeBudgetForMath || minBudget));
  const sliderPct = ((clampedSliderVal - minBudget) / (maxSliderBudget - minBudget)) * 100;
  const sliderTrackBg = isDarkMode
    ? `linear-gradient(to right, #2563eb ${sliderPct}%, #334155 ${sliderPct}%)`
    : `linear-gradient(to right, #2563eb ${sliderPct}%, #cbd5e1 ${sliderPct}%)`;

  const perDayAmount = Math.round(safeBudgetForMath / Math.max(1, Number(prefs.days) || 1));
  const shouldShowForm = isExtend || !generatedTrip || showFormWhenRevealed;

  return (
    <motion.aside
      initial={{ opacity: 0, x: -20 }}
      animate={{ opacity: 1, x: 0 }}
      exit={{ opacity: 0, x: -20 }}
      transition={{ duration: 0.3, ease: [0.16, 1, 0.3, 1] }}
      onMouseDown={(e) => e.stopPropagation()}
      onWheel={(e) => e.stopPropagation()}
      className={`
        pointer-events-auto w-[400px] max-w-[calc(100vw-3rem)] max-h-full
        overflow-y-auto floating-glass-scroll p-6 rounded-2xl
        bg-white/92 dark:bg-slate-900/92 backdrop-blur-xl
        border border-slate-200/80 dark:border-slate-700/60 shadow-2xl
        ${className}
      `}
    >
      {/* ================================================================== */}
      {/* HEADER                                                             */}
      {/* ================================================================== */}
      <div className="pb-4 mb-5 border-b border-slate-200/80 dark:border-slate-800 flex items-start justify-between gap-3">
        <div className="min-w-0">
          <div className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full bg-blue-50 dark:bg-blue-950/60 border border-blue-200/70 dark:border-blue-800/60 text-blue-600 dark:text-blue-400 text-[11px] font-semibold uppercase tracking-wider mb-2">
            <Compass size={12} strokeWidth={1.75} />
            <span>{isExtend ? 'Extend Active Journey' : 'Curated Island Concierge'}</span>
          </div>
          <h2 className="font-serif text-2xl font-semibold text-slate-900 dark:text-slate-100 tracking-tight leading-snug">
            {isExtend ? 'Extend Your Trip' : 'Smart Trip Planner'}
          </h2>
          <p className="text-xs text-slate-600 dark:text-slate-400 mt-1 leading-relaxed">
            {isExtend
              ? 'Add consecutive days, local attractions, and stays onto your route.'
              : 'Share your pace, stay preferences, and budget — we assemble a tailored Sri Lankan itinerary.'}
          </p>
        </div>

        {isExtend && onClose && (
          <button
            type="button"
            onClick={onClose}
            aria-label="Close Extend Trip Panel"
            className="p-2 rounded-xl bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 hover:bg-slate-200 dark:hover:bg-slate-700 transition cursor-pointer flex-shrink-0"
          >
            <X size={16} />
          </button>
        )}
      </div>

      {/* ================================================================== */}
      {/* POST-GENERATION SUMMARY BANNER (Create Mode Only)                  */}
      {/* ================================================================== */}
      {!isExtend && generatedTrip && tripSummaryStats && (
        <motion.div
          initial={{ opacity: 0, y: -8 }}
          animate={{ opacity: 1, y: 0 }}
          className="p-4 mb-5 rounded-xl bg-blue-50/80 dark:bg-slate-800/80 border border-blue-200 dark:border-blue-800/60 space-y-3"
        >
          <div className="flex items-start justify-between gap-2">
            <div className="min-w-0">
              <span className="inline-flex items-center gap-1 text-[11px] font-semibold uppercase tracking-wider text-blue-600 dark:text-blue-400">
                <Compass size={11} strokeWidth={1.75} />
                Recommended Destination
              </span>
              <h3 className="font-serif text-xl font-semibold text-slate-900 dark:text-slate-100 leading-tight mt-0.5">
                {generatedTrip.destination}, Sri Lanka
              </h3>
            </div>
            <span className="px-2.5 py-1 rounded-lg bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-900 dark:text-slate-100 tabular-nums flex-shrink-0">
              ${generatedTrip.totalEstimatedCost} / ${generatedTrip.budget}
            </span>
          </div>

          <p className="text-xs text-slate-600 dark:text-slate-300 leading-relaxed">
            {generatedTrip.surpriseReason}
          </p>

          {generatedTrip.weatherSummary && (
            <div className="px-3 py-2 rounded-lg bg-blue-50/90 dark:bg-blue-950/50 border border-blue-200/70 dark:border-blue-800/60 flex items-center justify-between gap-2 text-[11px] font-semibold text-blue-700 dark:text-blue-300">
              <span className="inline-flex items-center gap-1.5">
                <CloudSun size={13} strokeWidth={1.75} />
                {generatedTrip.weatherSummary.condition}
              </span>
              <span className="tabular-nums">{generatedTrip.weatherSummary.tempMaxC}°C · {Math.round(generatedTrip.weatherSummary.rainProbability || 0)}% rain</span>
            </div>
          )}

          {/* Route Summary (Start -> Destination -> End) */}
          <div className="px-3 py-2 rounded-lg bg-white/90 dark:bg-slate-900/80 border border-slate-200/70 dark:border-slate-700 text-[11px] font-semibold text-slate-700 dark:text-slate-200 flex flex-wrap items-center gap-1.5">
            <span className="inline-flex items-center gap-1 text-emerald-600 dark:text-emerald-400">
              <Navigation size={11} />
              {generatedTrip.startLocation}
            </span>
            <span className="text-slate-400">→</span>
            <span className="text-blue-600 dark:text-blue-400">{generatedTrip.destination}</span>
            <span className="text-slate-400">→</span>
            <span className="inline-flex items-center gap-1 text-rose-600 dark:text-rose-400">
              <Flag size={11} />
              {generatedTrip.isRoundTrip
                ? `${generatedTrip.endLocation} (Round Trip)`
                : generatedTrip.endLocation}
            </span>
          </div>

          <div className="grid grid-cols-2 gap-2 text-xs font-medium">
            <div className="flex items-center gap-1.5 px-3 py-2 rounded-lg bg-white/90 dark:bg-slate-900/80 text-slate-700 dark:text-slate-200">
              <MapPin size={14} className="text-orange-500 flex-shrink-0" />
              <span>{tripSummaryStats.placesCount} Places</span>
            </div>
            <div className="flex items-center gap-1.5 px-3 py-2 rounded-lg bg-white/90 dark:bg-slate-900/80 text-slate-700 dark:text-slate-200">
              <BedDouble size={14} strokeWidth={1.75} className="text-blue-600 dark:text-blue-400 flex-shrink-0" />
              <span>
                {generatedTrip.daysCount} {generatedTrip.daysCount === 1 ? 'Day' : 'Days'}
                {Number(generatedTrip.totalRouteDistanceKm) > 0 ? ` · ${generatedTrip.totalRouteDistanceKm} km` : ''}
              </span>
            </div>
          </div>

          <div className="flex flex-col gap-2.5 pt-1">
            <button
              type="button"
              onClick={() => onConfirmTrip && onConfirmTrip(generatedTrip)}
              className="w-full min-h-[44px] py-2.5 px-4 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-sm font-semibold shadow-md shadow-emerald-600/20 flex items-center justify-center gap-2 transition cursor-pointer"
            >
              <CheckCircle2 size={16} className="text-white" />
              <span>Confirm &amp; Manage Trip</span>
            </button>

            <button
              type="button"
              onClick={handleReset}
              className="w-full min-h-[40px] py-2 px-4 rounded-xl bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-800 border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200 text-xs font-semibold flex items-center justify-center gap-1.5 transition cursor-pointer"
            >
              <RotateCcw size={14} />
              <span>Reset Trip</span>
            </button>
          </div>

          <button
            type="button"
            onClick={() => setShowFormWhenRevealed(prev => !prev)}
            className="w-full pt-2.5 border-t border-blue-200/70 dark:border-slate-700 text-xs font-semibold text-blue-700 dark:text-blue-300 flex items-center justify-center gap-1.5 hover:underline cursor-pointer"
          >
            <SlidersHorizontal size={13} />
            <span>{showFormWhenRevealed ? 'Hide Preferences' : 'Edit Preferences / Regenerate'}</span>
            {showFormWhenRevealed ? <ChevronUp size={14} /> : <ChevronDown size={14} />}
          </button>
        </motion.div>
      )}

      {/* ================================================================== */}
      {/* FORM FIELDS                                                        */}
      {/* ================================================================== */}
      <AnimatePresence initial={false}>
        {shouldShowForm && (
          <motion.form
            key="planner-form"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            onSubmit={handleSubmit}
            noValidate
            className="space-y-5"
          >
            {/* 1. START & END LOCATION (Create Mode) */}
            {!isExtend && (
              <div className="space-y-4">
                <SearchableLocationField
                  id="planner-start-location"
                  label="Start Location"
                  required
                  icon={Navigation}
                  iconColorClass="text-emerald-600 dark:text-emerald-400"
                  value={prefs.startLocation}
                  onChange={(val) => {
                    setPrefs(prev => ({ ...prev, startLocation: val }));
                    if (startError) setStartError('');
                  }}
                  placeholder="Select starting city (e.g. Colombo)"
                  error={startError}
                />

                <SearchableLocationField
                  id="planner-end-location"
                  label="End Location"
                  required={false}
                  icon={Flag}
                  iconColorClass="text-rose-500 dark:text-rose-400"
                  value={prefs.endLocation}
                  onChange={(val) => setPrefs(prev => ({ ...prev, endLocation: val }))}
                  placeholder="Same as Start Location (Round Trip)"
                  helperText="Leave blank to return to your starting point."
                />
              </div>
            )}

            {/* 2. BUDGET */}
            <div className="space-y-2.5">
              <div className="flex items-center justify-between gap-2">
                <label
                  htmlFor={`planner-budget-${mode}`}
                  className="text-xs sm:text-sm font-semibold text-slate-800 dark:text-slate-200"
                >
                  {isExtend ? 'Extra Budget (USD)' : 'Budget'}
                </label>
                <span className="px-2.5 py-1 rounded-lg bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-200 text-xs font-semibold flex-shrink-0">
                  ${perDayAmount} / day
                </span>
              </div>

              <div>
                <div
                  className={`flex items-center rounded-xl border bg-white dark:bg-slate-800 px-3.5 py-2.5 focus-within:ring-2 focus-within:ring-blue-500 transition ${
                    budgetError
                      ? 'border-red-500 dark:border-red-500'
                      : 'border-slate-300 dark:border-slate-700'
                  }`}
                >
                  <span className="text-slate-500 dark:text-slate-400 font-semibold mr-2 select-none">
                    $
                  </span>
                  <input
                    id={`planner-budget-${mode}`}
                    type="number"
                    min={50}
                    max={5000}
                    step={1}
                    value={prefs.budgetInput}
                    onChange={(e) => handleBudgetInputChange(e.target.value)}
                    placeholder="350"
                    className="w-full !bg-transparent border-0 p-0 text-sm font-semibold text-slate-900 dark:text-white outline-none focus:ring-0"
                  />
                </div>
                {budgetError && (
                  <p className="text-xs text-red-600 dark:text-red-400 mt-1 font-medium">
                    {budgetError}
                  </p>
                )}
              </div>

              <div className="space-y-1.5 pt-0.5">
                <input
                  type="range"
                  min={minBudget}
                  max={maxSliderBudget}
                  step={25}
                  value={clampedSliderVal}
                  onChange={(e) => handleBudgetSliderChange(e.target.value)}
                  aria-label="Budget range slider"
                  style={{ background: sliderTrackBg }}
                  className="custom-slider-track"
                />
                <div className="flex items-center justify-between text-xs font-medium text-slate-500 dark:text-slate-400">
                  <span>${minBudget}</span>
                  <span>${maxSliderBudget.toLocaleString()}+</span>
                </div>
              </div>
            </div>

            {/* 3. TRAVEL DAYS */}
            <div className="space-y-2">
              <span className="text-xs sm:text-sm font-semibold text-slate-800 dark:text-slate-200 block">
                {isExtend ? 'Extra Days to Add' : 'Travel Duration'}
              </span>
              <div className={`grid ${isExtend ? 'grid-cols-3' : 'grid-cols-5'} gap-2`}>
                {dayOptions.map((day) => {
                  const active = prefs.days === day;
                  return (
                    <button
                      key={day}
                      type="button"
                      onClick={() => setPrefs(prev => ({ ...prev, days: day }))}
                      className={`min-h-[38px] py-2 px-1.5 text-xs font-medium rounded-xl transition cursor-pointer flex items-center justify-center ${
                        active ? ACTIVE_PILL_CLASS : INACTIVE_PILL_CLASS
                      }`}
                    >
                      {isExtend ? `+${day}d` : `${day} ${day === 1 ? 'Day' : 'Days'}`}
                    </button>
                  );
                })}
              </div>
            </div>

            {/* 4. TRAVEL PARTNERS */}
            <div className="space-y-2">
              <span className="text-xs sm:text-sm font-semibold text-slate-800 dark:text-slate-200 block">
                Travel Partners
              </span>
              <div className="grid grid-cols-4 gap-2.5">
                {PARTNER_OPTIONS.map((p) => {
                  const Icon = p.icon;
                  const active = prefs.partners === p.id;
                  return (
                    <button
                      key={p.id}
                      type="button"
                      onClick={() => setPrefs(prev => ({ ...prev, partners: p.id }))}
                      className={`py-3 px-2 rounded-xl flex flex-col items-center justify-center gap-1.5 transition cursor-pointer ${
                        active ? ACTIVE_PILL_CLASS : INACTIVE_PILL_CLASS
                      }`}
                    >
                      <Icon
                        size={17}
                        strokeWidth={1.75}
                        className={active ? 'text-white' : 'text-slate-500 dark:text-slate-400'}
                      />
                      <span className="text-xs leading-none">{p.label}</span>
                    </button>
                  );
                })}
              </div>
            </div>

            {/* 5. VEHICLE AVAILABILITY */}
            <div className="space-y-2">
              <span className="text-xs sm:text-sm font-semibold text-slate-800 dark:text-slate-200 block">
                Do you have a vehicle?
              </span>
              <div className="grid grid-cols-2 gap-2.5">
                <button
                  type="button"
                  onClick={() => setPrefs(prev => ({ ...prev, hasVehicle: true }))}
                  className={`min-h-[38px] py-2 px-3 text-xs sm:text-sm rounded-xl transition cursor-pointer flex items-center justify-center ${
                    prefs.hasVehicle ? ACTIVE_PILL_CLASS : INACTIVE_PILL_CLASS
                  }`}
                >
                  Yes, I have a vehicle
                </button>
                <button
                  type="button"
                  onClick={() => setPrefs(prev => ({ ...prev, hasVehicle: false }))}
                  className={`min-h-[38px] py-2 px-3 text-xs sm:text-sm rounded-xl transition cursor-pointer flex items-center justify-center ${
                    !prefs.hasVehicle ? ACTIVE_PILL_CLASS : INACTIVE_PILL_CLASS
                  }`}
                >
                  No, need transport
                </button>
              </div>
            </div>

            {/* 6. TRIP VIBE */}
            <div className="space-y-2">
              <div className="flex items-center justify-between gap-2">
                <span className="text-xs sm:text-sm font-semibold text-slate-800 dark:text-slate-200">
                  Trip Pace &amp; Vibe
                </span>
                <span className="text-xs text-slate-500 dark:text-slate-400">
                  Select 1–2
                </span>
              </div>
              <div className="flex flex-wrap gap-2">
                {VIBE_OPTIONS.map((v) => {
                  const VibeIcon = v.icon;
                  const active = prefs.vibes.includes(v.id);
                  return (
                    <button
                      key={v.id}
                      type="button"
                      onClick={() => handleToggleVibe(v.id)}
                      className={`min-h-[38px] py-2 px-3 text-xs sm:text-sm rounded-xl inline-flex items-center gap-1.5 transition cursor-pointer ${
                        active ? ACTIVE_PILL_CLASS : INACTIVE_PILL_CLASS
                      }`}
                    >
                      <VibeIcon size={14} strokeWidth={1.75} />
                      <span>{v.label}</span>
                    </button>
                  );
                })}
              </div>
            </div>

            {/* LEARNED PERSONALIZATION INSIGHT PILLS */}
            {!isExtend && learnedProfile?.hasLearnedSignals && (
              <div className="p-3 rounded-xl bg-blue-50/90 dark:bg-blue-950/40 border border-blue-200/80 dark:border-blue-800/60 space-y-2">
                <div className="flex items-center justify-between gap-2">
                  <span className="inline-flex items-center gap-1.5 text-[11px] font-semibold text-blue-700 dark:text-blue-300">
                    <Compass size={12} strokeWidth={1.75} />
                    <span>{ignorePersonalization ? 'Personalization Paused' : learnedProfile.summaryLabel}</span>
                  </span>
                  <button
                    type="button"
                    onClick={() => setIgnorePersonalization(prev => !prev)}
                    className="text-[11px] font-semibold px-2 py-0.5 rounded-md bg-white dark:bg-slate-900 border border-blue-200 dark:border-slate-700 text-slate-700 dark:text-slate-200 hover:border-blue-400 cursor-pointer"
                  >
                    {ignorePersonalization ? 'Re-enable' : 'Override'}
                  </button>
                </div>
                {!ignorePersonalization && (
                  <div className="flex flex-wrap gap-1.5">
                    {learnedProfile.comfortTier && (
                      <span className="px-2 py-0.5 rounded-md bg-white dark:bg-slate-900 text-[10px] font-semibold text-slate-700 dark:text-slate-300 border border-slate-200/80 dark:border-slate-700">
                        {learnedProfile.comfortTier}
                      </span>
                    )}
                    {(learnedProfile.topVibes || []).slice(0, 2).map(v => (
                      <span
                        key={v.name}
                        className="px-2 py-0.5 rounded-md bg-white dark:bg-slate-900 text-[10px] font-semibold text-blue-700 dark:text-blue-300 border border-blue-200/70 dark:border-blue-800/60 tabular-nums"
                      >
                        {v.name} ({Math.round((v.score || 0.5) * 100)}%)
                      </span>
                    ))}
                  </div>
                )}
              </div>
            )}

            {/* 7. ACCOMMODATION & STAY DESCRIPTION */}
            <div className="space-y-2">
              <div className="flex items-center justify-between gap-2">
                <label
                  htmlFor={`planner-notes-${mode}`}
                  className="text-xs sm:text-sm font-semibold text-slate-800 dark:text-slate-200 flex items-center gap-1.5"
                >
                  <BedDouble size={14} strokeWidth={1.75} className="text-blue-600 dark:text-blue-400" />
                  <span>Ideal Stay Description</span>
                </label>
                <span className="text-xs font-medium text-slate-500 dark:text-slate-400 px-2 py-0.5 rounded-md bg-slate-100 dark:bg-slate-800 flex-shrink-0">
                  Optional
                </span>
              </div>
              <textarea
                id={`planner-notes-${mode}`}
                rows={3}
                value={prefs.accommodationDescription}
                onChange={(e) => setPrefs(prev => ({
                  ...prev,
                  accommodationDescription: e.target.value,
                  description: e.target.value
                }))}
                placeholder="Describe your ideal stay: quiet eco-villa, infinity pool, tea plantation view..."
                className="w-full p-3 text-sm rounded-xl border border-slate-300 dark:border-slate-700 !bg-white dark:!bg-slate-800 text-slate-900 dark:text-white placeholder:text-slate-400 outline-none focus:ring-2 focus:ring-blue-500 resize-none"
              />
            </div>

            {/* 8. PRIMARY GENERATE CTA */}
            <div className="pt-1">
              <button
                type="submit"
                disabled={isGenerating}
                className="w-full min-h-[48px] py-3.5 px-5 rounded-full bg-blue-600 hover:bg-blue-700 text-white font-semibold text-sm shadow-sm flex items-center justify-center gap-2 transition-colors cursor-pointer disabled:opacity-65 disabled:cursor-not-allowed"
              >
                {isGenerating ? (
                  <>
                    <Loader2 size={16} className="animate-spin text-white" />
                    <span className="text-white">
                      {isExtend ? 'Adding Extra Days...' : 'Building Your Itinerary...'}
                    </span>
                  </>
                ) : (
                  <>
                    <Route size={16} strokeWidth={1.75} className="text-white" />
                    <span className="text-white">
                      {isExtend
                        ? 'Add Extra Days'
                        : generatedTrip
                          ? 'Update Itinerary'
                          : 'Plan My Trip'}
                    </span>
                  </>
                )}
              </button>

              {isGenerating && (
                <p className="text-xs text-center text-blue-600 dark:text-blue-400 font-medium mt-2.5">
                  Analyzing Sri Lanka&apos;s hidden gems...
                </p>
              )}
            </div>
          </motion.form>
        )}
      </AnimatePresence>
    </motion.aside>
  );
}
