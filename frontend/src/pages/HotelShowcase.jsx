import { useState, useEffect, useMemo } from 'react';
import { useSearchParams } from 'react-router-dom';
import api, { toArray } from '../services/api';
import HotelCard from '../components/ui/HotelCard';
import SkeletonCard from '../components/ui/SkeletonCard';
import SearchForm from '../components/ui/SearchForm';
import { SlidersHorizontal, X, MapPin } from 'lucide-react';
import './styles/hotelPage.css';

const CURATED_FILTERS = [
  'All Stays',
  'Hill Country',
  'Coastal',
  'Cultural Triangle',
  'Boutique Villas',
];

function matchesCollectionFilter(hotel, category) {
  if (category === 'All Stays') return true;
  const city = (hotel?.city || '').toLowerCase();
  const region = (hotel?.region || hotel?.province || '').toLowerCase();
  const propType = (hotel?.property_type || '').toLowerCase();

  if (category === 'Hill Country') {
    return (
      ['ella', 'nuwara eliya', 'kandy'].some((c) => city.includes(c)) ||
      region.includes('hill') ||
      region.includes('highland') ||
      region.includes('uva')
    );
  }
  if (category === 'Coastal') {
    return (
      ['galle', 'mirissa', 'unawatuna', 'colombo', 'trincomalee'].some((c) =>
        city.includes(c)
      ) ||
      region.includes('coast') ||
      region.includes('southern')
    );
  }
  if (category === 'Cultural Triangle') {
    return (
      ['sigiriya', 'dambulla', 'anuradhapura', 'polonnaruwa', 'kandy'].some((c) =>
        city.includes(c)
      ) || region.includes('cultural')
    );
  }
  if (category === 'Boutique Villas') {
    return (
      propType.includes('boutique') ||
      propType.includes('villa') ||
      propType.includes('heritage') ||
      propType.includes('eco')
    );
  }
  return true;
}

const HotelShowcase = () => {
  const [searchParams, setSearchParams] = useSearchParams();

  const [allHotels, setAllHotels] = useState([]);
  const [topHotels, setTopHotels] = useState([]);
  const [newHotels, setNewHotels] = useState([]);
  const [loading, setLoading] = useState(true);

  const [activeCollection, setActiveCollection] = useState('All Stays');
  const [sortBy, setSortBy] = useState('recommended');

  const [priceRange, setPriceRange] = useState([0, 100000]);
  const [selectedRating, setSelectedRating] = useState(0);
  const [selectedAmenities, setSelectedAmenities] = useState([]);
  const [isMobileFilterOpen, setIsMobileFilterOpen] = useState(false);

  useEffect(() => {
    const fetchData = async () => {
      try {
        setLoading(true);
        const [allRes, topRes, newRes] = await Promise.all([
          api.get('/hotels'),
          api.get('/hotels/top-rated'),
          api.get('/hotels/newest'),
        ]);

        const allData = toArray(allRes.data);
        const topData = toArray(topRes.data);
        const newData = toArray(newRes.data);

        setAllHotels(allData);
        setTopHotels(topData.length > 0 ? topData : allData);
        setNewHotels(newData.length > 0 ? newData : allData);
      } catch (err) {
        console.error('Fetch error:', err);
        setAllHotels([]);
        setTopHotels([]);
        setNewHotels([]);
      } finally {
        setLoading(false);
      }
    };
    fetchData();
  }, []);

  const locationQuery = searchParams.get('location') || '';
  const isSearching =
    locationQuery !== '' || selectedAmenities.length > 0 || selectedRating > 0;

  const curatedList = useMemo(() => {
    const source = topHotels.length > 0 ? topHotels : allHotels;
    const filtered = source.filter((h) => matchesCollectionFilter(h, activeCollection));

    const sorted = [...filtered];
    if (sortBy === 'price-asc') {
      sorted.sort(
        (a, b) =>
          Number(a.price_per_night_from ?? a.price_per_night ?? a.price ?? 0) -
          Number(b.price_per_night_from ?? b.price_per_night ?? b.price ?? 0)
      );
    } else if (sortBy === 'price-desc') {
      sorted.sort(
        (a, b) =>
          Number(b.price_per_night_from ?? b.price_per_night ?? b.price ?? 0) -
          Number(a.price_per_night_from ?? a.price_per_night ?? a.price ?? 0)
      );
    } else if (sortBy === 'rating') {
      sorted.sort(
        (a, b) =>
          Number(b.rating_average ?? b.rating ?? 0) -
          Number(a.rating_average ?? a.rating ?? 0)
      );
    }
    return sorted;
  }, [topHotels, allHotels, activeCollection, sortBy]);

  const filteredHotels = useMemo(() => {
    if (!isSearching) return [];
    const query = locationQuery.toLowerCase().trim();
    return allHotels.filter((hotel) => {
      const matchesSearch =
        !query ||
        (hotel.name || '').toLowerCase().includes(query) ||
        (hotel.city || '').toLowerCase().includes(query) ||
        (hotel.state || '').toLowerCase().includes(query) ||
        (hotel.address_line_1 || '').toLowerCase().includes(query) ||
        (hotel.country || '').toLowerCase().includes(query);
      const price = parseFloat(hotel.base_price_per_night || hotel.price || 0);
      const matchesPrice = price >= priceRange[0] && price <= priceRange[1];
      const rating = parseFloat(hotel.rating_average || hotel.rating || 0);
      const matchesRating = rating >= selectedRating;
      const matchesAmenities =
        selectedAmenities.length === 0 ||
        selectedAmenities.every((filter) => {
          const list = Array.isArray(hotel.amenities) ? hotel.amenities : [];
          return list.some((a) => {
            const name = typeof a === 'string' ? a : a?.name;
            return name && name.toLowerCase().includes(filter.toLowerCase());
          });
        });
      return matchesSearch && matchesPrice && matchesRating && matchesAmenities;
    });
  }, [allHotels, locationQuery, priceRange, selectedRating, selectedAmenities, isSearching]);

  const handleClearFilters = () => {
    setSearchParams({});
    setSelectedAmenities([]);
    setSelectedRating(0);
    setPriceRange([0, 100000]);
  };

  const amenitiesList = ['Wi-Fi', 'Pool', 'Parking', 'Air Conditioning', 'Breakfast', 'Spa'];

  const renderSkeletons = (count = 4) => (
    <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-x-6 gap-y-10">
      {Array(count)
        .fill(0)
        .map((_, i) => (
          <SkeletonCard key={i} />
        ))}
    </div>
  );

  return (
    <div className="page-wrapper pb-20">
      {/* EDITORIAL HERO + STRADDLING SEARCH BAR */}
      <div className="modern-header compact">
        <div className="header-bg-overlay" />
        <div className="header-content-centered">
          <p className="hero-eyebrow">CURATED SRI LANKAN SANCTUARIES</p>
          <h1>Stay somewhere unforgettable in Sri Lanka</h1>
          <p className="hero-subtitle">
            Curated villas, tea-country estates, and coastal retreats across the island.
          </p>
          <div className="floating-search-bar compact-bar">
            <SearchForm />
          </div>
        </div>
      </div>

      {isSearching ? (
        <div className="main-layout-grid">
          <button
            type="button"
            className="mobile-filter-btn"
            onClick={() => setIsMobileFilterOpen(true)}
          >
            <SlidersHorizontal size={18} /> Filters
          </button>

          <aside className={`filter-sidebar ${isMobileFilterOpen ? 'mobile-open' : ''}`}>
            <div className="sidebar-header-mobile">
              <h3>Filters</h3>
              <button type="button" onClick={() => setIsMobileFilterOpen(false)}>
                <X size={20} />
              </button>
            </div>
            <div className="sidebar-sticky-content">
              <div className="filter-card">
                <div className="card-header">
                  <h4>Max Price</h4>
                  <span className="price-tag">${priceRange[1].toLocaleString()}</span>
                </div>
                <div className="histogram-wrapper">
                  <input
                    type="range"
                    min="0"
                    max="1000"
                    step="10"
                    value={Math.min(priceRange[1], 1000)}
                    onChange={(e) => setPriceRange([0, Number(e.target.value)])}
                    className="modern-range"
                  />
                </div>
              </div>

              <div className="filter-card">
                <div className="card-header">
                  <h4>Guest Rating</h4>
                </div>
                <select
                  value={selectedRating}
                  onChange={(e) => setSelectedRating(Number(e.target.value))}
                  className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 py-2 text-sm text-slate-800 dark:text-slate-100 outline-none"
                >
                  <option value="0">All Ratings</option>
                  <option value="3">3.0+ Stars</option>
                  <option value="4">4.0+ Stars</option>
                  <option value="4.5">4.5+ Stars</option>
                </select>
              </div>

              <div className="filter-card">
                <div className="card-header">
                  <h4>Amenities</h4>
                </div>
                <div className="amenities-scroll-area">
                  {amenitiesList.map((am) => (
                    <label key={am} className="amenity-row">
                      <input
                        type="checkbox"
                        checked={selectedAmenities.includes(am)}
                        onChange={(e) => {
                          if (e.target.checked)
                            setSelectedAmenities([...selectedAmenities, am]);
                          else
                            setSelectedAmenities(
                              selectedAmenities.filter((x) => x !== am)
                            );
                        }}
                      />
                      <span className="custom-check" />
                      <span className="amenity-name">{am}</span>
                    </label>
                  ))}
                </div>
              </div>

              <button
                type="button"
                onClick={handleClearFilters}
                className="btn-primary-outline w-full"
              >
                Clear Filters
              </button>
            </div>
          </aside>

          <main className="results-feed">
            <div className="results-toolbar">
              <div className="result-count">
                <strong>{loading ? 'Searching...' : filteredHotels.length}</strong> properties found
              </div>
            </div>

            {loading ? (
              renderSkeletons(6)
            ) : filteredHotels.length > 0 ? (
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-x-6 gap-y-10">
                {filteredHotels.map((hotel) => (
                  <HotelCard key={hotel.id || hotel._id} hotel={hotel} />
                ))}
              </div>
            ) : (
              <div className="empty-state">
                <div className="empty-icon">
                  <MapPin size={32} />
                </div>
                <h3>No sanctuaries matched</h3>
                <p>Try broadening your destination or clearing active filters.</p>
                <button
                  type="button"
                  onClick={handleClearFilters}
                  className="btn-primary-outline"
                >
                  View all properties
                </button>
              </div>
            )}
          </main>
        </div>
      ) : (
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 pt-10 space-y-16">
          {/* SECTION 1: CURATED COLLECTION */}
          <section>
            <div className="flex flex-col lg:flex-row lg:items-end justify-between gap-5 mb-8">
              <div>
                <p className="text-[11px] font-semibold uppercase tracking-[0.18em] text-neutral-500 dark:text-neutral-400 m-0">
                  CURATED COLLECTION
                </p>
                <div className="flex items-baseline gap-3 mt-1.5 flex-wrap">
                  <h2 className="text-2xl sm:text-3xl font-bold tracking-tight text-neutral-900 dark:text-white m-0">
                    Handpicked Stays
                  </h2>
                  <span className="text-sm text-neutral-500 dark:text-neutral-400">
                    {curatedList.length} {curatedList.length === 1 ? 'property' : 'properties'} available
                  </span>
                </div>
              </div>

              {/* Category Filter Strip + Clean Sort Select */}
              <div className="flex flex-wrap items-center gap-2.5">
                <div className="flex flex-wrap items-center gap-1.5">
                  {CURATED_FILTERS.map((cat) => {
                    const active = activeCollection === cat;
                    return (
                      <button
                        key={cat}
                        type="button"
                        onClick={() => setActiveCollection(cat)}
                        className={`px-3.5 py-1.5 rounded-full text-xs font-medium transition-all cursor-pointer border ${
                          active
                            ? 'bg-neutral-900 dark:bg-white text-white dark:text-neutral-900 border-neutral-900 dark:border-white shadow-sm'
                            : 'bg-white dark:bg-slate-800/80 text-neutral-600 dark:text-neutral-300 border-neutral-200 dark:border-slate-700 hover:border-neutral-400 dark:hover:border-slate-500'
                        }`}
                      >
                        {cat}
                      </button>
                    );
                  })}
                </div>

                <div className="hidden sm:block h-5 w-px bg-neutral-200 dark:bg-slate-700 mx-1" />

                <label className="inline-flex items-center gap-1.5 text-xs text-neutral-500 dark:text-neutral-400">
                  <span>Sort by:</span>
                  <select
                    value={sortBy}
                    onChange={(e) => setSortBy(e.target.value)}
                    className="bg-transparent font-semibold text-neutral-900 dark:text-neutral-100 outline-none cursor-pointer"
                  >
                    <option value="recommended" className="dark:bg-slate-900">Recommended</option>
                    <option value="price-asc" className="dark:bg-slate-900">Price: Low to High</option>
                    <option value="price-desc" className="dark:bg-slate-900">Price: High to Low</option>
                    <option value="rating" className="dark:bg-slate-900">Highest Rated</option>
                  </select>
                </label>
              </div>
            </div>

            {loading ? (
              renderSkeletons(4)
            ) : curatedList.length > 0 ? (
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-x-6 gap-y-10">
                {curatedList.map((hotel) => (
                  <HotelCard key={hotel.id || hotel._id} hotel={hotel} />
                ))}
              </div>
            ) : (
              <div className="empty-state">
                <h3>No properties in {activeCollection} yet</h3>
                <p>Explore all sanctuaries across Sri Lanka instead.</p>
                <button
                  type="button"
                  onClick={() => setActiveCollection('All Stays')}
                  className="btn-primary-outline"
                >
                  Show All Stays
                </button>
              </div>
            )}
          </section>

          {/* SECTION 2: NEW ARRIVALS */}
          {newHotels.length > 0 && (
            <section className="pt-8 border-t border-neutral-200/70 dark:border-slate-800">
              <div className="flex items-end justify-between gap-4 mb-8">
                <div>
                  <p className="text-[11px] font-semibold uppercase tracking-[0.18em] text-neutral-500 dark:text-neutral-400 m-0">
                    RECENT ADDITIONS
                  </p>
                  <h2 className="text-2xl sm:text-3xl font-bold tracking-tight text-neutral-900 dark:text-white mt-1.5 m-0">
                    New &amp; Notable Stays
                  </h2>
                </div>
              </div>

              {loading ? (
                renderSkeletons(4)
              ) : (
                <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-x-6 gap-y-10">
                  {newHotels.slice(0, 4).map((hotel) => (
                    <HotelCard key={`new-${hotel.id || hotel._id}`} hotel={hotel} />
                  ))}
                </div>
              )}
            </section>
          )}
        </div>
      )}
    </div>
  );
};

export default HotelShowcase;
