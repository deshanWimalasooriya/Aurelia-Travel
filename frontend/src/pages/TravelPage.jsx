import React, { useState, useEffect, useRef } from 'react';
import { useNavigate } from 'react-router-dom';
import { motion, AnimatePresence } from 'framer-motion';
import {
  Compass, Search, Route, CheckCircle2, ChevronUp, ChevronDown
} from 'lucide-react';

import TripPlannerPanel from '../components/smart-plan/TripPlannerPanel';
import SurpriseTripMap from '../components/smart-plan/SurpriseTripMap';
import SkeletonCard from '../components/ui/SkeletonCard';
import { generateDummyTrip } from '../data/dummySurpriseTrips';
import { smartPlanAPI, tripAPI, profileAPI } from '../services/api';
import { normalizeServerTripToUi, serializeUiTripForBackend } from '../utils/tripMapper';
import './styles/travelPage.css';

const GENERATION_STEPS = [
  { label: 'Analyzing your vibe & budget preferences...', icon: Compass },
  { label: 'Finding hidden gems across Sri Lanka...', icon: Search },
  { label: 'Matching stays & plotting your ordered route...', icon: Route }
];

export default function TravelPage() {
  const navigate = useNavigate();

  const [generatedTrip, setGeneratedTrip] = useState(null);
  const [isGenerating, setIsGenerating] = useState(false);
  const [loadingStepIndex, setLoadingStepIndex] = useState(0);
  const [mobilePanelOpen, setMobilePanelOpen] = useState(true);
  const [learnedProfile, setLearnedProfile] = useState(null);
  const timerRef = useRef(null);

  useEffect(() => {
    let active = true;
    profileAPI.getPreferences()
      .then((res) => {
        if (active && res?.data?.data) {
          setLearnedProfile(res.data.data);
        }
      })
      .catch(() => {});
    return () => { active = false; };
  }, []);

  // Cycle loading steps smoothly during the 2.5s generation animation
  useEffect(() => {
    let interval;
    if (isGenerating) {
      setLoadingStepIndex(0);
      interval = setInterval(() => {
        setLoadingStepIndex(prev => Math.min(GENERATION_STEPS.length - 1, prev + 1));
      }, 850);
    }
    return () => clearInterval(interval);
  }, [isGenerating]);

  // Cleanup any pending timeout on unmount
  useEffect(() => {
    return () => {
      if (timerRef.current) clearTimeout(timerRef.current);
    };
  }, []);

  // Generate Surprise Trip via live Spring Boot -> FastAPI ML pipeline with clean offline fallback
  const handleGenerate = async (prefs) => {
    setIsGenerating(true);
    if (timerRef.current) clearTimeout(timerRef.current);

    const minDelay = new Promise((resolve) => {
      timerRef.current = setTimeout(resolve, 1400);
    });

    try {
      const apiPromise = smartPlanAPI.generate({
        startLocation: prefs.startLocation,
        endLocation: prefs.endLocation,
        budget: prefs.budget,
        days: prefs.days,
        partners: prefs.partners,
        hasVehicle: prefs.hasVehicle,
        vibes: prefs.vibes,
        accommodationDescription: prefs.accommodationDescription || prefs.description || '',
        description: prefs.description || prefs.accommodationDescription || '',
        ignorePersonalization: Boolean(prefs.ignorePersonalization),
        isSurprise: true,
      });

      const [res] = await Promise.all([apiPromise, minDelay]);
      if (res?.data?.days) {
        setGeneratedTrip(normalizeServerTripToUi(res.data, prefs));
        setIsGenerating(false);
        return;
      }
    } catch (err) {
      await minDelay;
      const allowFallback = import.meta.env.VITE_ENABLE_OFFLINE_FALLBACK !== 'false';
      if (!allowFallback) {
        console.error('Smart Plan API failed:', err);
        setIsGenerating(false);
        return;
      }
      console.warn('Using offline dummy fallback for Smart Plan:', err?.message || err);
    }

    const fallbackTrip = generateDummyTrip(prefs);
    setGeneratedTrip(fallbackTrip);
    setIsGenerating(false);
  };

  // Reset back to clean initial empty Sri Lanka map state
  const handleResetTrip = () => {
    setGeneratedTrip(null);
  };

  // Confirm & persist trip to localStorage (+ Spring Boot /api/trips/save & ML feedback when authenticated)
  const handleConfirmTrip = async (tripToConfirm) => {
    let activeTrip = tripToConfirm || generatedTrip;
    if (!activeTrip) return;

    try {
      tripAPI.sendFeedback({
        destinationCity: activeTrip.destination,
        itemType: 'TRIP',
        actionType: 'CONFIRMED',
        rewardSignal: 1.0,
        contextSnapshot: { vibes: activeTrip.vibes, hasVehicle: activeTrip.hasVehicle, budget: activeTrip.budget },
      }).catch(() => {});

      const savedRes = await tripAPI.saveTrip(serializeUiTripForBackend(activeTrip)).catch(() => null);
      if (savedRes?.data?.data) {
        activeTrip = normalizeServerTripToUi(savedRes.data.data, activeTrip);
      }
      localStorage.setItem('aurelia_active_trip', JSON.stringify(activeTrip));
    } catch (err) {
      console.warn('Could not persist active trip:', err);
    }

    navigate('/trip-dashboard', { state: { trip: activeTrip } });
  };

  return (
    <div className="travel-plan-page relative w-full h-full overflow-hidden bg-slate-100 dark:bg-slate-950">
      
      {/* ==================================================================== */}
      {/* 1. REUSABLE COLOR-CODED MAP (Direct Sibling, z-0 isolate)            */}
      {/* ==================================================================== */}
      <SurpriseTripMap
        trip={generatedTrip}
        hasLeftOverlay={mobilePanelOpen}
      />

      {/* ==================================================================== */}
      {/* 2. MOBILE PANEL COLLAPSE TOGGLE (< md)                               */}
      {/* ==================================================================== */}
      <div className="md:hidden fixed bottom-4 left-1/2 -translate-x-1/2 z-[1060]">
        <button
          type="button"
          onClick={() => setMobilePanelOpen(prev => !prev)}
          className="px-5 py-2.5 rounded-full bg-slate-900/95 dark:bg-blue-600 text-white text-xs font-bold shadow-2xl border border-white/20 flex items-center gap-2 cursor-pointer backdrop-blur-md"
        >
          <Compass size={14} strokeWidth={1.75} className="text-blue-300" />
          <span>{mobilePanelOpen ? 'View Map' : 'Open Trip Planner'}</span>
          {mobilePanelOpen ? <ChevronDown size={14} /> : <ChevronUp size={14} />}
        </button>
      </div>

      {/* ==================================================================== */}
      {/* 3. REUSABLE LEFT TRIP PLANNER CONTAINER (Balanced Overlay Lane)      */}
      {/* ==================================================================== */}
      <div className="absolute inset-y-6 left-6 z-[1050] flex items-center pointer-events-none">
        <AnimatePresence>
          {mobilePanelOpen && (
            <TripPlannerPanel
              mode="create"
              isGenerating={isGenerating}
              generatedTrip={generatedTrip}
              learnedProfile={learnedProfile}
              onGenerate={handleGenerate}
              onConfirmTrip={handleConfirmTrip}
              onResetTrip={handleResetTrip}
              className="my-auto"
            />
          )}
        </AnimatePresence>
      </div>

      {/* ==================================================================== */}
      {/* 4. 2.5s MULTI-STEP GENERATION ANIMATION OVERLAY                      */}
      {/* ==================================================================== */}
      <AnimatePresence>
        {isGenerating && (
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            className="fixed inset-0 z-[2000] flex items-center justify-center p-4 bg-slate-950/75 backdrop-blur-xl"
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
                <h3 className="font-serif text-2xl font-semibold text-slate-900 dark:text-white">
                  Curating Your Sri Lanka Itinerary
                </h3>
                <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
                  Evaluating boutique stays, local weather outlooks, and shortest-path island routes.
                </p>
              </div>

              <div className="bg-slate-100/80 dark:bg-slate-800/80 rounded-2xl p-4 border border-slate-200/60 dark:border-slate-700/60 text-left space-y-3">
                {GENERATION_STEPS.map((step, idx) => {
                  const StepIcon = step.icon;
                  const isActive = idx === loadingStepIndex;
                  const isCompleted = idx < loadingStepIndex;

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
                        className={`w-7 h-7 rounded-xl flex items-center justify-center flex-shrink-0 transition-colors ${
                          isActive
                            ? 'bg-blue-600 text-white shadow-sm'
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
                <span className="text-[11px] font-bold uppercase tracking-wider text-slate-400 dark:text-slate-500 block mb-3 text-left">
                  Curating Stays &amp; Route Preview
                </span>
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
