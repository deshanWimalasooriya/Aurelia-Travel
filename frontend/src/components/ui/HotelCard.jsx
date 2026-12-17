import { Star, Heart } from 'lucide-react';
import { Link } from 'react-router-dom';
import { useWishlist } from '../../context/WishlistContext';
import './styles/HotelCard.css';

const REGION_BY_CITY = {
  Ella: 'Central Highlands',
  'Nuwara Eliya': 'Hill Country',
  Kandy: 'Central Highlands',
  Sigiriya: 'Cultural Triangle',
  Dambulla: 'Cultural Triangle',
  Anuradhapura: 'Cultural Triangle',
  Polonnaruwa: 'Cultural Triangle',
  Galle: 'Southern Coast',
  Mirissa: 'Southern Coast',
  Unawatuna: 'Southern Coast',
  Colombo: 'Western Coast',
};

const FALLBACK_HIGHLIGHTS = [
  'Infinity pool',
  'Mountain view',
  'Breakfast included',
];

const HotelCard = ({ hotel }) => {
  const ratingRaw = Number(hotel?.rating_average || hotel?.rating || 0);
  const ratingDisplay = ratingRaw > 0 ? ratingRaw.toFixed(2) : null;
  const reviewCount = Number(hotel?.total_reviews ?? hotel?.review_count ?? 0);

  const city = hotel?.city || 'Sri Lanka';
  const region =
    hotel?.region ||
    REGION_BY_CITY[city] ||
    hotel?.province ||
    hotel?.country ||
    'Sri Lanka';
  const locationDisplay = `${city}, ${region}`;

  const rawAmenities = Array.isArray(hotel?.amenities) ? hotel.amenities : [];
  const amenityLabels = rawAmenities
    .map((a) => (typeof a === 'string' ? a : a?.name))
    .filter(Boolean)
    .slice(0, 3);
  const highlightsText = (amenityLabels.length > 0 ? amenityLabels : FALLBACK_HIGHLIGHTS).join(' · ');

  const startPrice = parseFloat(
    hotel?.price_per_night_from ??
      hotel?.base_price_per_night ??
      hotel?.price_per_night ??
      hotel?.min_price ??
      hotel?.price ??
      0
  );

  const imageSrc =
    hotel?.main_image ||
    hotel?.image_url ||
    hotel?.imageUrl ||
    'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=900&q=80';

  const { isInWishlist, toggleWishlist } = useWishlist();
  const isSaved = isInWishlist(hotel?.id);

  return (
    <Link
      to={`/hotel/${hotel?.id}`}
      className="aurelia-hotel-card group flex flex-col bg-transparent rounded-2xl transition-all duration-300 hover:-translate-y-0.5 no-underline"
    >
      {/* 4:3 Photography Container */}
      <div className="relative aspect-[4/3] w-full rounded-2xl overflow-hidden bg-slate-200 dark:bg-slate-800 border border-neutral-200/70 dark:border-neutral-800/80">
        <img
          src={imageSrc}
          alt={hotel?.name || 'Aurelia Sanctuary'}
          loading="lazy"
          className="w-full h-full object-cover transition-transform duration-500 ease-out group-hover:scale-105"
        />

        <button
          type="button"
          aria-label={isSaved ? 'Remove from wishlist' : 'Save to wishlist'}
          onClick={(e) => {
            e.preventDefault();
            e.stopPropagation();
            toggleWishlist(hotel);
          }}
          className={`absolute top-3 right-3 z-10 w-9 h-9 rounded-full flex items-center justify-center transition-all duration-200 cursor-pointer border border-white/25 ${
            isSaved
              ? 'bg-white/95 text-rose-500 shadow-sm'
              : 'bg-black/25 backdrop-blur-md text-white hover:bg-white hover:text-rose-500'
          }`}
        >
          <Heart size={16} fill={isSaved ? 'currentColor' : 'none'} strokeWidth={2} />
        </button>
      </div>

      {/* Tight Editorial Details */}
      <div className="pt-3.5 flex flex-col flex-1">
        {/* Row 1: Title + Single Inline Rating */}
        <div className="flex items-start justify-between gap-3">
          <h3 className="font-semibold text-[16px] leading-snug text-neutral-900 dark:text-neutral-100 truncate m-0">
            {hotel?.name}
          </h3>
          {ratingDisplay && (
            <div className="flex items-center gap-1 shrink-0 text-[13px] pt-0.5">
              <Star size={13} className="text-neutral-900 dark:text-amber-400 fill-current" />
              <span className="font-semibold text-neutral-900 dark:text-neutral-100 tabular-nums">
                {ratingDisplay}
              </span>
              {reviewCount > 0 && (
                <span className="text-neutral-400 dark:text-neutral-500 tabular-nums">
                  ({reviewCount})
                </span>
              )}
            </div>
          )}
        </div>

        {/* Row 2: City & Region */}
        <p className="text-sm text-neutral-500 dark:text-neutral-400 mt-0.5 truncate m-0">
          {locationDisplay}
        </p>

        {/* Row 3: Real Highlights / Amenities */}
        <p className="text-xs text-neutral-500 dark:text-neutral-400 mt-1.5 truncate m-0">
          {highlightsText}
        </p>

        {/* Row 4: Clean Tabular Pricing Footer */}
        <div className="pt-3 mt-3 border-t border-neutral-200/70 dark:border-neutral-800 flex items-baseline justify-between">
          <div>
            {startPrice > 0 ? (
              <>
                <span className="font-semibold text-base text-neutral-900 dark:text-white tabular-nums">
                  ${startPrice.toFixed(0)}
                </span>
                <span className="text-sm font-normal text-neutral-500 dark:text-neutral-400">
                  {' '}/ night
                </span>
              </>
            ) : (
              <span className="text-sm font-medium text-neutral-700 dark:text-neutral-300">
                View rates
              </span>
            )}
          </div>
          <span className="text-xs font-medium text-neutral-400 dark:text-neutral-500 group-hover:text-neutral-900 dark:group-hover:text-white transition-colors">
            View stay →
          </span>
        </div>
      </div>
    </Link>
  );
};

export default HotelCard;
