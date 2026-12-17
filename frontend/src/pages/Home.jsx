import { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  BedDouble,
  CloudSun,
  Route,
  Compass,
  SlidersHorizontal,
  Navigation,
  ArrowRight
} from 'lucide-react';
import api from '../services/api';

const HERO_IMAGE =
  'https://images.unsplash.com/photo-1582719508461-905c673771fd?auto=format&fit=crop&w=1920&q=85';

const FINAL_CTA_IMAGE =
  'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=1800&q=80';

const HIGHLIGHTS = [
  {
    icon: BedDouble,
    title: 'Curated Island Stays',
    subtitle: 'Handpicked tea-country villas, heritage courtyards, and coastal retreats.'
  },
  {
    icon: CloudSun,
    title: 'Live Weather Intelligence',
    subtitle: 'Daily monsoon and highland forecasts balanced across indoor and outdoor stops.'
  },
  {
    icon: Route,
    title: 'Shortest-Path Routing',
    subtitle: 'Terrain-aware Dijkstra road sequencing to keep island travel unhurried.'
  },
  {
    icon: Compass,
    title: 'Adaptive Personalization',
    subtitle: 'Recommendations calibrated gently to the comfort tier and pace you prefer.'
  }
];

const APPROACH_CARDS = [
  {
    icon: SlidersHorizontal,
    title: 'Tailored to Your Taste',
    description:
      'Describe your ideal stay in plain words—from quiet infinity-pool villas to colonial manor houses—and see properties ranked for comfort, setting, and budget.'
  },
  {
    icon: CloudSun,
    title: 'Weather-Aware & Shortest-Path Routes',
    description:
      'Every itinerary pairs real-time Sri Lankan weather outlooks with hill- and coast-weighted shortest-path sequencing so you spend less time in transit.'
  },
  {
    icon: Navigation,
    title: 'Live Trip Companion',
    description:
      'Start your confirmed route on the road with gentle GPS stop tracking, instant hotel or activity swaps, and effortless trip reuse for future holidays.'
  }
];

const REGIONS = [
  {
    name: 'Hill Country',
    query: 'Ella',
    subtitle: 'Ella, Kandy & Nuwara Eliya · Tea estates & misty peaks',
    image: 'https://images.unsplash.com/photo-1589182373726-e4f658ab50f0?auto=format&fit=crop&w=900&q=80'
  },
  {
    name: 'Southern Coast',
    query: 'Galle',
    subtitle: 'Galle Fort & Mirissa · Coral coves & Dutch ramparts',
    image: 'https://images.unsplash.com/photo-1507525428034-b723cf961d3e?auto=format&fit=crop&w=900&q=80'
  },
  {
    name: 'Cultural Triangle',
    query: 'Sigiriya',
    subtitle: 'Sigiriya & Dambulla · Ancient rock citadels & temples',
    image: 'https://images.unsplash.com/photo-1586613835341-78c143aef52c?auto=format&fit=crop&w=900&q=80'
  },
  {
    name: 'Colombo & West',
    query: 'Colombo',
    subtitle: 'Colombo & Negombo · Ocean promenades & coastal dining',
    image: 'https://images.unsplash.com/photo-1540541338287-41700207dee6?auto=format&fit=crop&w=900&q=80'
  }
];

const Home = () => {
  const navigate = useNavigate();
  const [propertyCount, setPropertyCount] = useState(null);

  useEffect(() => {
    api.get('/platform/stats/public')
      .then(res => {
        const count = res?.data?.data?.hotels;
        if (Number.isFinite(Number(count)) && Number(count) > 0) {
          setPropertyCount(Number(count));
        }
      })
      .catch(() => {});
  }, []);

  return (
    <div className="bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100">
      {/* 1. HERO BANNER */}
      <section className="relative min-h-[540px] lg:min-h-[620px] flex items-center overflow-hidden">
        <img
          src={HERO_IMAGE}
          alt="Sunlit coastal sanctuary in Sri Lanka"
          className="absolute inset-0 w-full h-full object-cover"
        />
        <div className="absolute inset-0 bg-gradient-to-r from-slate-950/75 via-slate-900/35 to-transparent" />

        <div className="relative z-10 w-full max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-20 lg:py-28">
          <div className="max-w-2xl space-y-6">
            <span className="inline-flex items-center px-3.5 py-1.5 rounded-full bg-white/15 backdrop-blur-md border border-white/25 text-white text-[11px] font-semibold uppercase tracking-[0.14em]">
              CURATED SRI LANKA TRAVEL
            </span>

            <h1 className="font-serif text-4xl sm:text-5xl lg:text-[3.5rem] font-semibold text-white leading-[1.08] tracking-tight">
              Discover Sri Lanka, effortlessly planned.
            </h1>

            <p className="text-base sm:text-lg text-slate-100/95 leading-relaxed max-w-xl">
              Handpicked boutique stays, weather-aware itineraries, and shortest-path island routes tailored to how you travel.
            </p>

            <div className="flex flex-wrap items-center gap-3.5 pt-2">
              <Link
                to="/travel-plan"
                className="inline-flex items-center gap-2 px-7 py-3.5 rounded-full bg-blue-600 hover:bg-blue-700 text-white text-sm font-semibold shadow-sm transition-colors"
              >
                <span>Plan My Trip</span>
                <ArrowRight size={16} strokeWidth={1.75} />
              </Link>
              <Link
                to="/hotel-showcase"
                className="inline-flex items-center gap-2 px-7 py-3.5 rounded-full bg-white/15 hover:bg-white/25 backdrop-blur-md border border-white/30 text-white text-sm font-semibold transition-colors"
              >
                <span>Explore Stays{propertyCount ? ` (${propertyCount})` : ''}</span>
              </Link>
            </div>
          </div>
        </div>
      </section>

      {/* 2. 4-COLUMN HIGHLIGHTS STRIP */}
      <section className="bg-white dark:bg-slate-950 border-b border-slate-200/80 dark:border-slate-800">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-12">
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-8">
            {HIGHLIGHTS.map((item) => {
              const Icon = item.icon;
              return (
                <div key={item.title} className="flex items-start gap-4">
                  <div className="rounded-xl p-2.5 bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-400 flex-shrink-0">
                    <Icon size={20} strokeWidth={1.75} />
                  </div>
                  <div>
                    <h2 className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                      {item.title}
                    </h2>
                    <p className="text-xs sm:text-sm text-slate-600 dark:text-slate-400 mt-1 leading-relaxed">
                      {item.subtitle}
                    </p>
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      </section>

      {/* 3. THE AURELIA APPROACH */}
      <section className="bg-slate-50 dark:bg-slate-900/50 py-16 lg:py-24">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
          <div className="max-w-2xl mx-auto text-center space-y-3 mb-12 lg:mb-16">
            <span className="text-xs font-semibold uppercase tracking-[0.14em] text-blue-600 dark:text-blue-400 block">
              THE AURELIA APPROACH
            </span>
            <h2 className="text-3xl sm:text-4xl font-semibold tracking-tight text-slate-900 dark:text-slate-100">
              Crafted Around How You Travel
            </h2>
            <p className="text-sm sm:text-base text-slate-600 dark:text-slate-400 leading-relaxed">
              Every journey across Sri Lanka balances scenic driving times, coastal or hill weather, and stays chosen for your pace.
            </p>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-6 lg:gap-8">
            {APPROACH_CARDS.map((card) => {
              const Icon = card.icon;
              return (
                <div
                  key={card.title}
                  className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200/80 dark:border-slate-800 p-7 shadow-sm shadow-slate-900/5 space-y-4"
                >
                  <div className="inline-flex rounded-xl p-2.5 bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-400">
                    <Icon size={22} strokeWidth={1.75} />
                  </div>
                  <h3 className="text-lg font-semibold text-slate-900 dark:text-slate-100 tracking-tight">
                    {card.title}
                  </h3>
                  <p className="text-sm text-slate-600 dark:text-slate-400 leading-relaxed">
                    {card.description}
                  </p>
                </div>
              );
            })}
          </div>
        </div>
      </section>

      {/* 4. EXPLORE BY REGION */}
      <section className="bg-white dark:bg-slate-950 py-16 lg:py-24">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
          <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4 mb-10 lg:mb-12">
            <div>
              <span className="text-xs font-semibold uppercase tracking-[0.14em] text-blue-600 dark:text-blue-400 block mb-2">
                EXPLORE BY REGION
              </span>
              <h2 className="text-3xl sm:text-4xl font-semibold tracking-tight text-slate-900 dark:text-slate-100">
                Discover Sri Lanka&apos;s Landscapes
              </h2>
            </div>
            <Link
              to="/hotel-showcase"
              className="inline-flex items-center gap-1.5 text-sm font-semibold text-blue-600 dark:text-blue-400 hover:underline"
            >
              <span>View all properties</span>
              <ArrowRight size={15} strokeWidth={1.75} />
            </Link>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-6">
            {REGIONS.map((region) => (
              <button
                key={region.name}
                type="button"
                onClick={() => navigate(`/hotels?search=${encodeURIComponent(region.query)}`)}
                className="group text-left rounded-2xl overflow-hidden bg-white dark:bg-slate-900 border border-slate-200/80 dark:border-slate-800 shadow-sm shadow-slate-900/5 transition-all hover:shadow-md cursor-pointer"
              >
                <div className="aspect-[3/4] relative overflow-hidden bg-slate-100 dark:bg-slate-800">
                  <img
                    src={region.image}
                    alt={`${region.name}, Sri Lanka`}
                    className="w-full h-full object-cover transition-transform duration-500 group-hover:scale-105"
                  />
                  <div className="absolute inset-0 bg-gradient-to-t from-slate-950/75 via-slate-950/15 to-transparent" />
                  <div className="absolute bottom-0 inset-x-0 p-5 text-white">
                    <h3 className="text-lg font-semibold tracking-tight">{region.name}</h3>
                    <p className="text-xs text-slate-200/90 mt-1 leading-relaxed">{region.subtitle}</p>
                  </div>
                </div>
              </button>
            ))}
          </div>
        </div>
      </section>

      {/* 5. FINAL EDITORIAL CTA BANNER */}
      <section className="bg-slate-50 dark:bg-slate-900/40 py-16 lg:py-24">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
          <div className="relative rounded-3xl overflow-hidden border border-slate-200/80 dark:border-slate-800 shadow-sm min-h-[340px] flex items-center">
            <img
              src={FINAL_CTA_IMAGE}
              alt="Sri Lankan highland boutique retreat"
              className="absolute inset-0 w-full h-full object-cover"
            />
            <div className="absolute inset-0 bg-gradient-to-r from-slate-950/80 via-slate-900/55 to-slate-900/25" />

            <div className="relative z-10 max-w-xl p-8 sm:p-12 lg:p-14 space-y-5">
              <span className="text-xs font-semibold uppercase tracking-[0.14em] text-blue-300 block">
                BESPOKE ISLAND ITINERARIES
              </span>
              <h2 className="font-serif text-3xl sm:text-4xl font-semibold text-white leading-tight">
                Ready for a calmer way to see Sri Lanka?
              </h2>
              <p className="text-sm sm:text-base text-slate-200 leading-relaxed">
                Share your travel pace, stay preferences, and dates. We assemble verified properties and shortest-path stops in moments.
              </p>
              <div className="flex flex-wrap items-center gap-3 pt-2">
                <Link
                  to="/travel-plan"
                  className="inline-flex items-center gap-2 px-6 py-3 rounded-full bg-blue-600 hover:bg-blue-700 text-white text-sm font-semibold transition-colors"
                >
                  <span>Build Smart Plan</span>
                  <ArrowRight size={15} strokeWidth={1.75} />
                </Link>
                <Link
                  to="/hotel-showcase"
                  className="inline-flex items-center gap-2 px-6 py-3 rounded-full bg-white/15 hover:bg-white/25 backdrop-blur-md border border-white/30 text-white text-sm font-semibold transition-colors"
                >
                  <span>Browse Stays</span>
                </Link>
              </div>
            </div>
          </div>
        </div>
      </section>
    </div>
  );
};

export default Home;
