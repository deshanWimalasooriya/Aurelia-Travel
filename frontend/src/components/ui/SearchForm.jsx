import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Search, MapPin, Calendar, User, Users, Loader2 } from 'lucide-react';
import './styles/SearchForm.css';

const SearchForm = () => {
  const navigate = useNavigate();

  const [searchData, setSearchData] = useState({
    destination: '',
    checkIn: '',
    checkOut: '',
    adults: 2,
    children: 0,
  });

  const [checkInFocused, setCheckInFocused] = useState(false);
  const [checkOutFocused, setCheckOutFocused] = useState(false);
  const [isSearching, setIsSearching] = useState(false);

  const todayIso = new Date().toISOString().split('T')[0];

  const handleInputChange = (e) => {
    const { name, value } = e.target;
    setSearchData((prev) => ({ ...prev, [name]: value }));
  };

  const handleSearch = (e) => {
    e.preventDefault();
    setIsSearching(true);

    const cleanedDestination = searchData.destination.trim();

    setTimeout(() => {
      const params = new URLSearchParams({
        location: cleanedDestination,
        checkIn: searchData.checkIn,
        checkOut: searchData.checkOut,
        adults: searchData.adults,
        children: searchData.children,
      }).toString();

      navigate(`/hotels?${params}`);
      setIsSearching(false);
    }, 350);
  };

  return (
    <form className="search-form-container" onSubmit={handleSearch}>
      {/* 1. Destination */}
      <div className="search-group destination-group">
        <label htmlFor="search-destination">
          <MapPin size={14} className="label-icon" />
          Where to?
        </label>
        <div className="input-wrapper">
          <input
            id="search-destination"
            type="text"
            name="destination"
            placeholder="Ella, Galle, Kandy..."
            value={searchData.destination}
            onChange={handleInputChange}
          />
        </div>
      </div>

      <div className="divider-vertical" />

      {/* 2. Check-in */}
      <div className="search-group date-group">
        <label htmlFor="search-checkin">
          <Calendar size={14} className="label-icon" />
          Check-in
        </label>
        <div className="input-wrapper">
          <input
            id="search-checkin"
            type={checkInFocused || searchData.checkIn ? 'date' : 'text'}
            name="checkIn"
            placeholder="Select date"
            min={todayIso}
            value={searchData.checkIn}
            onFocus={() => setCheckInFocused(true)}
            onBlur={() => {
              if (!searchData.checkIn) setCheckInFocused(false);
            }}
            onChange={(e) => {
              const newCheckIn = e.target.value;
              const nextDay = newCheckIn
                ? new Date(new Date(newCheckIn).getTime() + 86400000).toISOString().split('T')[0]
                : '';
              setSearchData((prev) => ({
                ...prev,
                checkIn: newCheckIn,
                checkOut:
                  nextDay && (!prev.checkOut || prev.checkOut <= newCheckIn)
                    ? nextDay
                    : prev.checkOut,
              }));
            }}
            className="date-input-field"
          />
        </div>
      </div>

      <div className="divider-vertical" />

      {/* 3. Check-out */}
      <div className="search-group date-group">
        <label htmlFor="search-checkout">
          <Calendar size={14} className="label-icon" />
          Check-out
        </label>
        <div className="input-wrapper">
          <input
            id="search-checkout"
            type={checkOutFocused || searchData.checkOut ? 'date' : 'text'}
            name="checkOut"
            placeholder="Select date"
            min={
              searchData.checkIn
                ? new Date(new Date(searchData.checkIn).getTime() + 86400000)
                    .toISOString()
                    .split('T')[0]
                : todayIso
            }
            value={searchData.checkOut}
            onFocus={() => setCheckOutFocused(true)}
            onBlur={() => {
              if (!searchData.checkOut) setCheckOutFocused(false);
            }}
            onChange={handleInputChange}
            className="date-input-field"
          />
        </div>
      </div>

      <div className="divider-vertical" />

      {/* 4. Adults */}
      <div className="search-group guest-group">
        <label htmlFor="search-adults">
          <User size={14} className="label-icon" />
          Adults
        </label>
        <div className="input-wrapper">
          <input
            id="search-adults"
            type="number"
            name="adults"
            min="1"
            max="12"
            value={searchData.adults}
            onChange={handleInputChange}
            className="guest-input"
          />
        </div>
      </div>

      <div className="divider-vertical" />

      {/* 5. Children */}
      <div className="search-group guest-group">
        <label htmlFor="search-children">
          <Users size={14} className="label-icon" />
          Children
        </label>
        <div className="input-wrapper">
          <input
            id="search-children"
            type="number"
            name="children"
            min="0"
            max="10"
            value={searchData.children}
            onChange={handleInputChange}
            className="guest-input"
          />
        </div>
      </div>

      {/* 6. Search CTA */}
      <button
        type="submit"
        className={`search-submit-btn ${isSearching ? 'loading' : ''}`}
        disabled={isSearching}
      >
        {isSearching ? (
          <Loader2 className="animate-spin" size={20} />
        ) : (
          <>
            <Search size={17} strokeWidth={1.75} />
            <span>Search</span>
          </>
        )}
      </button>
    </form>
  );
};

export default SearchForm;
