import React from 'react';
import { Link } from 'react-router-dom';
import { Clock, ShieldCheck, Route, CloudSun, Compass, ArrowRight, BedDouble } from 'lucide-react';

const HERO_IMAGE =
  'https://images.unsplash.com/photo-1586613835341-78c143aef52c?auto=format&fit=crop&w=1800&q=85';

const STORY_IMAGE =
  'https://images.unsplash.com/photo-1582719508461-905c673771fd?auto=format&fit=crop&w=1200&q=80';

const PILLARS = [
  {
    icon: BedDouble,
    title: 'Curated Sri Lankan Stays',
    description:
      'Every villa, tea-estate bungalow, and coastal retreat is reviewed for hospitality, comfort, and proximity to scenic routes.'
  },
  {
    icon: Route,
    title: 'Shortest-Path Island Routing',
    description:
      'Road-weighted Dijkstra sequencing accounts for Sri Lanka’s coastal highways and winding hill-country passes to reduce transit fatigue.'
  },
  {
    icon: CloudSun,
    title: 'Weather-Aware Planning',
    description:
      'Live regional forecasts help pair misty mornings with covered tea factories or temples, and clear afternoons with scenic viewpoints.'
  },
  {
    icon: ShieldCheck,
    title: 'Adaptive Personalization',
    description:
      'As you customize hotels or swap activities, your travel profile refines gently—never forcing choices, always respecting your budget.'
  }
];

const About = () => {
  return (
    <div className="bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100">
      {/* 1. EDITORIAL HERO */}
      <section className="relative min-h-[420px] lg:min-h-[480px] flex items-center overflow-hidden">
        <img
          src={HERO_IMAGE}
          alt="Sigiriya landscape in Sri Lanka"
          className="absolute inset-0 w-full h-full object-cover"
        />
        <div className="absolute inset-0 bg-gradient-to-r from-slate-950/80 via-slate-900/45 to-slate-900/20" />

        <div className="relative z-10 w-full max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-16 lg:py-24">
          <div className="max-w-2xl space-y-4">
            <span className="inline-flex items-center px-3.5 py-1.5 rounded-full bg-white/15 backdrop-blur-md border border-white/25 text-white text-[11px] font-semibold uppercase tracking-[0.14em]">
              OUR PHILOSOPHY
            </span>
            <h1 className="font-serif text-4xl sm:text-5xl font-semibold text-white leading-[1.1] tracking-tight">
              A calmer way to travel across Sri Lanka.
            </h1>
            <p className="text-base text-slate-100/90 leading-relaxed max-w-xl">
              Aurelia Travel brings boutique hospitality, transparent pricing, and intelligent island routing together so planning feels as restorative as the trip itself.
            </p>
          </div>
        </div>
      </section>

      {/* 2. EDITORIAL STORY SPLIT */}
      <section className="py-16 lg:py-24 bg-white dark:bg-slate-950">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-12 lg:gap-16 items-center">
            <div className="space-y-5">
              <span className="text-xs font-semibold uppercase tracking-[0.14em] text-blue-600 dark:text-blue-400 block">
                DESIGNED FOR REAL TRAVEL
              </span>
              <h2 className="text-3xl sm:text-4xl font-semibold tracking-tight text-slate-900 dark:text-slate-100">
                From scattered spreadsheets to one cohesive itinerary.
              </h2>
              <p className="text-sm sm:text-base text-slate-600 dark:text-slate-400 leading-relaxed">
                Coordinating coastal transfers, hill-country estates, and reliable weather forecasts across Sri Lanka often takes dozens of open tabs. Aurelia connects verified local stays directly with road-aware day schedules.
              </p>
              <p className="text-sm sm:text-base text-slate-600 dark:text-slate-400 leading-relaxed">
                Whether you prefer unhurried tea-estate mornings in Ella, heritage walks inside Galle Fort, or live turn-by-turn progress on the road, every route remains editable at any moment.
              </p>
              <div className="pt-2 flex flex-wrap gap-3">
                <Link
                  to="/travel-plan"
                  className="inline-flex items-center gap-2 px-6 py-3 rounded-full bg-blue-600 hover:bg-blue-700 text-white text-sm font-semibold transition-colors"
                >
                  <span>Start Planning</span>
                  <ArrowRight size={15} strokeWidth={1.75} />
                </Link>
                <Link
                  to="/hotel-showcase"
                  className="inline-flex items-center gap-2 px-6 py-3 rounded-full bg-slate-100 hover:bg-slate-200 dark:bg-slate-800 dark:hover:bg-slate-700 text-slate-900 dark:text-slate-100 text-sm font-semibold transition-colors"
                >
                  <span>Browse Properties</span>
                </Link>
              </div>
            </div>

            <div className="rounded-2xl overflow-hidden border border-slate-200/80 dark:border-slate-800 shadow-sm aspect-[4/3]">
              <img
                src={STORY_IMAGE}
                alt="Boutique resort courtyard in Sri Lanka"
                className="w-full h-full object-cover"
              />
            </div>
          </div>
        </div>
      </section>

      {/* 3. FOUR PILLARS (ALABASTER SECTION) */}
      <section className="py-16 lg:py-24 bg-slate-50 dark:bg-slate-900/50 border-t border-slate-200/80 dark:border-slate-800">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
          <div className="max-w-2xl mb-12 space-y-2.5">
            <span className="text-xs font-semibold uppercase tracking-[0.14em] text-blue-600 dark:text-blue-400 block">
              HOW AURELIA WORKS
            </span>
            <h2 className="text-3xl sm:text-4xl font-semibold tracking-tight text-slate-900 dark:text-slate-100">
              Thoughtful logistics behind every stay.
            </h2>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-6">
            {PILLARS.map((item) => {
              const Icon = item.icon;
              return (
                <div
                  key={item.title}
                  className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200/80 dark:border-slate-800 p-6 shadow-sm shadow-slate-900/5 space-y-3.5"
                >
                  <div className="inline-flex rounded-xl p-2.5 bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-400">
                    <Icon size={20} strokeWidth={1.75} />
                  </div>
                  <h3 className="text-base font-semibold text-slate-900 dark:text-slate-100">
                    {item.title}
                  </h3>
                  <p className="text-sm text-slate-600 dark:text-slate-400 leading-relaxed">
                    {item.description}
                  </p>
                </div>
              );
            })}
          </div>
        </div>
      </section>
    </div>
  );
};

export default About;
