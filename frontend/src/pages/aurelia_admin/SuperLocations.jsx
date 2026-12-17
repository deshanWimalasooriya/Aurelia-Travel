import React, { useState, useEffect, useMemo, useRef } from 'react';
import {
  MapContainer,
  TileLayer,
  Marker,
  Popup,
  ZoomControl,
  useMap,
  useMapEvents
} from 'react-leaflet';
import 'leaflet/dist/leaflet.css';
import L from 'leaflet';
import { motion, AnimatePresence } from 'framer-motion';
import {
  MapPin, Search, Plus, Download, Edit3, Trash2, X, Car,
  Clock, DollarSign, Star, Sparkles, CheckCircle2, AlertCircle,
  Compass, Users, ShieldCheck, Loader2, RefreshCw
} from 'lucide-react';
import api from '../../services/api';
import {
  SRI_LANKA_PROVINCES,
  PROVINCE_DISTRICTS,
  ALL_DISTRICTS,
  SRI_LANKA_CITY_COORDS
} from '../../data/sriLankaRegions';

// Fix default Leaflet marker asset URLs in Vite
delete L.Icon.Default.prototype._getIconUrl;
L.Icon.Default.mergeOptions({
  iconRetinaUrl: 'https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.7.1/images/marker-icon-2x.png',
  iconUrl: 'https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.7.1/images/marker-icon.png',
  shadowUrl: 'https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.7.1/images/marker-shadow.png'
});

const CATEGORY_OPTIONS = ['Nature', 'Culture', 'History', 'Adventure', 'Relaxation', 'Beach'];
const VIBE_TAG_OPTIONS = ['Chill', 'Calm', 'Adventure', 'Nature', 'Culture', 'Beach', 'Romantic'];
const PARTNER_OPTIONS = ['Solo', 'Couple', 'Friends', 'Family'];
const BUDGET_TIERS = ['budget', 'mid', 'luxury'];
const ACCESSIBILITY_OPTIONS = ['easy', 'moderate', 'offroad'];
const TIME_OF_DAY_OPTIONS = ['morning', 'afternoon', 'sunset', 'evening', 'any'];
const CROWD_OPTIONS = ['low', 'medium', 'high'];

const CATEGORY_BADGE_COLORS = {
  Nature: 'bg-emerald-50 text-emerald-700 border-emerald-200',
  Culture: 'bg-purple-50 text-purple-700 border-purple-200',
  History: 'bg-amber-50 text-amber-700 border-amber-200',
  Adventure: 'bg-orange-50 text-orange-700 border-orange-200',
  Relaxation: 'bg-sky-50 text-sky-700 border-sky-200',
  Beach: 'bg-cyan-50 text-cyan-700 border-cyan-200'
};

// Fallback sample dataset displayed only if backend DB hasn't been seeded/connected yet
const SAMPLE_FALLBACK_LOCATIONS = [
  {
    id: 1, name: 'Galle Dutch Fort & Ramparts', city: 'Galle', province: 'Southern', district: 'Galle',
    category: 'History', latitude: 6.0267, longitude: 80.2168, estimated_duration_mins: 150, entry_fee_usd: 0,
    rating: 4.9, vibe_tags: ['Culture', 'Chill', 'Romantic'], ideal_partners: ['Solo', 'Couple', 'Friends', 'Family'],
    budget_tier: 'budget', requires_own_vehicle: false, road_accessibility: 'easy', best_time_of_day: 'sunset',
    crowd_level: 'high', popularity_score: 9.8,
    image_url: 'https://images.unsplash.com/photo-1588598198321-9735fd52455b?auto=format&fit=crop&w=600&q=80',
    description: 'UNESCO cobblestone fortress peninsula dotted with artisan cafes and ocean ramparts.'
  },
  {
    id: 2, name: 'Nine Arches Bridge, Ella', city: 'Ella', province: 'Uva', district: 'Badulla',
    category: 'Culture', latitude: 6.8768, longitude: 81.0608, estimated_duration_mins: 90, entry_fee_usd: 0,
    rating: 4.9, vibe_tags: ['Calm', 'Nature', 'Romantic'], ideal_partners: ['Solo', 'Couple', 'Friends', 'Family'],
    budget_tier: 'budget', requires_own_vehicle: false, road_accessibility: 'easy', best_time_of_day: 'morning',
    crowd_level: 'high', popularity_score: 9.8,
    image_url: 'https://images.unsplash.com/photo-1589182373726-e4f658ab50f0?auto=format&fit=crop&w=600&q=80',
    description: 'Dramatic colonial-era stone viaduct spanning lush hill-country tea ravines.'
  },
  {
    id: 3, name: 'Sigiriya Lion Rock Fortress', city: 'Sigiriya', province: 'Central', district: 'Matale',
    category: 'History', latitude: 7.9570, longitude: 80.7603, estimated_duration_mins: 180, entry_fee_usd: 30,
    rating: 5.0, vibe_tags: ['Adventure', 'Culture'], ideal_partners: ['Solo', 'Couple', 'Friends', 'Family'],
    budget_tier: 'luxury', requires_own_vehicle: true, road_accessibility: 'easy', best_time_of_day: 'morning',
    crowd_level: 'high', popularity_score: 9.9,
    image_url: 'https://images.unsplash.com/photo-1588598198321-9735fd52455b?auto=format&fit=crop&w=600&q=80',
    description: '5th-century sky citadel rising dramatically above Central Province forests.'
  },
  {
    id: 4, name: 'Nallur Kandaswamy Kovil', city: 'Jaffna', province: 'Northern', district: 'Jaffna',
    category: 'Culture', latitude: 9.6745, longitude: 80.0294, estimated_duration_mins: 90, entry_fee_usd: 0,
    rating: 4.9, vibe_tags: ['Culture', 'Calm'], ideal_partners: ['Solo', 'Couple', 'Family'],
    budget_tier: 'budget', requires_own_vehicle: false, road_accessibility: 'easy', best_time_of_day: 'morning',
    crowd_level: 'medium', popularity_score: 9.0,
    image_url: 'https://images.unsplash.com/photo-1546708973-b339540b5162?auto=format&fit=crop&w=600&q=80',
    description: 'Grand golden-gopuram Hindu temple centerpiece of Northern Sri Lankan heritage.'
  },
  {
    id: 5, name: 'Pigeon Island Marine Park', city: 'Trincomalee', province: 'Eastern', district: 'Trincomalee',
    category: 'Nature', latitude: 8.7214, longitude: 81.2039, estimated_duration_mins: 180, entry_fee_usd: 25,
    rating: 4.8, vibe_tags: ['Beach', 'Adventure', 'Nature'], ideal_partners: ['Couple', 'Friends', 'Family'],
    budget_tier: 'mid', requires_own_vehicle: false, road_accessibility: 'easy', best_time_of_day: 'morning',
    crowd_level: 'medium', popularity_score: 9.1,
    image_url: 'https://images.unsplash.com/photo-1544551763-46a013bb70d5?auto=format&fit=crop&w=600&q=80',
    description: 'Coral reef island off Nilaveli Beach teeming with marine biodiversity.'
  },
  {
    id: 6, name: 'Sinharaja Rainforest UNESCO Reserve', city: 'Ratnapura', province: 'Sabaragamuwa', district: 'Ratnapura',
    category: 'Nature', latitude: 6.4055, longitude: 80.4192, estimated_duration_mins: 240, entry_fee_usd: 15,
    rating: 4.9, vibe_tags: ['Nature', 'Adventure', 'Calm'], ideal_partners: ['Solo', 'Couple', 'Friends'],
    budget_tier: 'mid', requires_own_vehicle: true, road_accessibility: 'offroad', best_time_of_day: 'morning',
    crowd_level: 'low', popularity_score: 9.1,
    image_url: 'https://images.unsplash.com/photo-1470071459604-3b5ec3a7fe05?auto=format&fit=crop&w=600&q=80',
    description: 'Primary tropical rainforest reserve brimming with endemic birds and waterfalls.'
  }
];

function createAdminPinIcon(isSelected = false, category = 'Nature') {
  const colorMap = {
    Nature: '#10b981',
    Culture: '#8b5cf6',
    History: '#d97706',
    Adventure: '#f97316',
    Relaxation: '#0ea5e9',
    Beach: '#06b6d4'
  };
  const bg = isSelected ? '#2563eb' : colorMap[category] || '#f97316';
  const ring = isSelected ? '0 0 0 6px rgba(37, 99, 235, 0.35), ' : '';

  return L.divIcon({
    className: 'admin-location-pin',
    html: `
      <div style="
        width: ${isSelected ? '32px' : '24px'};
        height: ${isSelected ? '32px' : '24px'};
        border-radius: 9999px;
        background: ${bg};
        border: 2.5px solid #ffffff;
        box-shadow: ${ring}0 6px 14px rgba(15, 23, 42, 0.3);
        display: flex;
        align-items: center;
        justify-content: center;
        color: #ffffff;
        transform: translate(-50%, -50%);
        transition: all 0.2s ease;
        cursor: pointer;
      ">
        <span style="width: ${isSelected ? '9px' : '6px'}; height: ${isSelected ? '9px' : '6px'}; border-radius: 50%; background: #ffffff;"></span>
      </div>
    `,
    iconSize: [0, 0],
    iconAnchor: [0, 0]
  });
}

// Fly to selected location & auto-open its marker popup
function MapSelectionController({ selectedLocation, filteredLocations, markerRefs }) {
  const map = useMap();

  useEffect(() => {
    if (selectedLocation && Number.isFinite(Number(selectedLocation.latitude)) && Number.isFinite(Number(selectedLocation.longitude))) {
      map.flyTo([Number(selectedLocation.latitude), Number(selectedLocation.longitude)], 13, {
        animate: true,
        duration: 1.0
      });

      const timer = setTimeout(() => {
        const marker = markerRefs.current[selectedLocation.id];
        if (marker && typeof marker.openPopup === 'function') {
          marker.openPopup();
        }
      }, 350);

      return () => clearTimeout(timer);
    }

    // Otherwise frame filtered markers across Sri Lanka
    if (filteredLocations && filteredLocations.length > 0) {
      const coords = filteredLocations
        .filter(l => Number.isFinite(Number(l.latitude)) && Number.isFinite(Number(l.longitude)))
        .map(l => [Number(l.latitude), Number(l.longitude)]);
      if (coords.length === 1) {
        map.flyTo(coords[0], 11, { animate: true, duration: 0.9 });
      } else if (coords.length > 1) {
        map.flyToBounds(L.latLngBounds(coords), {
          padding: [40, 40],
          maxZoom: 11,
          animate: true,
          duration: 0.9
        });
      }
    }
  }, [selectedLocation, filteredLocations, markerRefs, map]);

  return null;
}

// Inline coordinate picker inside Add/Edit Modal
function ModalMapClickPicker({ position, onPick }) {
  useMapEvents({
    click(e) {
      onPick(Number(e.latlng.lat.toFixed(6)), Number(e.latlng.lng.toFixed(6)));
    }
  });
  return position ? <Marker position={position} /> : null;
}

const EMPTY_FORM = {
  name: '',
  province: 'Central',
  district: 'Kandy',
  city: 'Kandy',
  category: 'Nature',
  latitude: '7.2906',
  longitude: '80.6337',
  estimated_duration_mins: '90',
  entry_fee_usd: '0',
  rating: '4.6',
  popularity_score: '8.0',
  vibe_tags: ['Nature', 'Calm'],
  ideal_partners: ['Solo', 'Couple', 'Friends', 'Family'],
  budget_tier: 'mid',
  requires_own_vehicle: false,
  road_accessibility: 'easy',
  best_time_of_day: 'morning',
  crowd_level: 'medium',
  image_url: 'https://images.unsplash.com/photo-1589182373726-e4f658ab50f0?auto=format&fit=crop&w=800&q=80',
  description: ''
};

export default function SuperLocations() {
  const [locations, setLocations] = useState([]);
  const [stats, setStats] = useState({ totalActive: 0, filteredCount: 0 });
  const [loading, setLoading] = useState(true);
  const [usingFallback, setUsingFallback] = useState(false);

  // Filters
  const [selectedProvince, setSelectedProvince] = useState('All Provinces');
  const [selectedDistrict, setSelectedDistrict] = useState('All Districts');
  const [selectedCategory, setSelectedCategory] = useState('All Categories');
  const [searchQuery, setSearchQuery] = useState('');

  // Selection synced between List and Map
  const [selectedLocation, setSelectedLocation] = useState(null);
  const markerRefs = useRef({});
  const cardRefs = useRef({});

  // Add/Edit Modal State
  const [modalOpen, setModalOpen] = useState(false);
  const [editingId, setEditingId] = useState(null);
  const [formState, setFormState] = useState(EMPTY_FORM);
  const [formError, setFormError] = useState('');
  const [saving, setSaving] = useState(false);

  // Toast
  const [toast, setToast] = useState(null);
  const notify = (msg, type = 'success') => {
    setToast({ msg, type });
    setTimeout(() => setToast(null), 3200);
  };

  // Cascading districts list based on selectedProvince
  const availableDistricts = useMemo(() => {
    if (selectedProvince === 'All Provinces') return ALL_DISTRICTS;
    return PROVINCE_DISTRICTS[selectedProvince] || [];
  }, [selectedProvince]);

  const modalDistrictOptions = useMemo(() => {
    return PROVINCE_DISTRICTS[formState.province] || ALL_DISTRICTS;
  }, [formState.province]);

  // Fetch locations from backend API whenever filters change
  const fetchLocations = async () => {
    setLoading(true);
    try {
      const params = {};
      if (selectedProvince !== 'All Provinces') params.province = selectedProvince;
      if (selectedDistrict !== 'All Districts') params.district = selectedDistrict;
      if (selectedCategory !== 'All Categories') params.category = selectedCategory;
      if (searchQuery.trim()) params.search = searchQuery.trim();

      const res = await api.get('/admin/locations', { params });
      if (res.data && res.data.success) {
        setLocations(res.data.data || []);
        setStats(res.data.stats || { totalActive: res.data.data?.length || 0, filteredCount: res.data.data?.length || 0 });
        setUsingFallback(false);
      } else {
        throw new Error('Unexpected response');
      }
    } catch (err) {
      console.warn('Admin Locations API unreachable, filtering local sample dataset:', err.message);
      const filteredLocal = SAMPLE_FALLBACK_LOCATIONS.filter(item => {
        if (selectedProvince !== 'All Provinces' && item.province !== selectedProvince) return false;
        if (selectedDistrict !== 'All Districts' && item.district !== selectedDistrict) return false;
        if (selectedCategory !== 'All Categories' && item.category !== selectedCategory) return false;
        if (searchQuery.trim()) {
          const q = searchQuery.trim().toLowerCase();
          return (
            item.name.toLowerCase().includes(q) ||
            item.city.toLowerCase().includes(q) ||
            item.district.toLowerCase().includes(q)
          );
        }
        return true;
      });
      setLocations(filteredLocal);
      setStats({ totalActive: SAMPLE_FALLBACK_LOCATIONS.length, filteredCount: filteredLocal.length });
      setUsingFallback(true);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchLocations();
  }, [selectedProvince, selectedDistrict, selectedCategory, searchQuery]);

  // Reset District automatically when Province changes
  const handleProvinceChange = (prov) => {
    setSelectedProvince(prov);
    setSelectedDistrict('All Districts');
    setSelectedLocation(null);
  };

  const handleSelectLocation = (loc, scrollIntoList = false) => {
    setSelectedLocation(loc);
    if (scrollIntoList && cardRefs.current[loc.id]) {
      cardRefs.current[loc.id].scrollIntoView({ behavior: 'smooth', block: 'nearest' });
    }
  };

  // Open Add Modal
  const handleOpenAdd = () => {
    const defaultProv = selectedProvince !== 'All Provinces' ? selectedProvince : 'Central';
    const defaultDist =
      selectedDistrict !== 'All Districts'
        ? selectedDistrict
        : (PROVINCE_DISTRICTS[defaultProv]?.[0] || 'Kandy');
    const coords = SRI_LANKA_CITY_COORDS[defaultDist] || { lat: 7.2906, lng: 80.6337 };

    setEditingId(null);
    setFormState({
      ...EMPTY_FORM,
      province: defaultProv,
      district: defaultDist,
      city: defaultDist,
      latitude: String(coords.lat),
      longitude: String(coords.lng)
    });
    setFormError('');
    setModalOpen(true);
  };

  // Open Edit Modal
  const handleOpenEdit = (e, loc) => {
    e.stopPropagation();
    setEditingId(loc.id);
    setFormState({
      name: loc.name || '',
      province: loc.province || 'Central',
      district: loc.district || 'Kandy',
      city: loc.city || loc.district || '',
      category: loc.category || 'Nature',
      latitude: String(loc.latitude ?? '7.2906'),
      longitude: String(loc.longitude ?? '80.6337'),
      estimated_duration_mins: String(loc.estimated_duration_mins ?? 90),
      entry_fee_usd: String(loc.entry_fee_usd ?? 0),
      rating: String(loc.rating ?? 4.5),
      popularity_score: String(loc.popularity_score ?? 7.5),
      vibe_tags: Array.isArray(loc.vibe_tags) && loc.vibe_tags.length > 0 ? loc.vibe_tags : ['Nature'],
      ideal_partners: Array.isArray(loc.ideal_partners) && loc.ideal_partners.length > 0 ? loc.ideal_partners : ['Solo', 'Couple'],
      budget_tier: loc.budget_tier || 'mid',
      requires_own_vehicle: Boolean(loc.requires_own_vehicle),
      road_accessibility: loc.road_accessibility || 'easy',
      best_time_of_day: loc.best_time_of_day || 'any',
      crowd_level: loc.crowd_level || 'medium',
      image_url: loc.image_url || '',
      description: loc.description || ''
    });
    setFormError('');
    setModalOpen(true);
  };

  const handleDelete = async (e, loc) => {
    e.stopPropagation();
    if (!window.confirm(`Remove "${loc.name}" from active ML locations?`)) return;

    try {
      await api.delete(`/admin/locations/${loc.id}`);
      notify(`Removed ${loc.name}`);
      if (selectedLocation?.id === loc.id) setSelectedLocation(null);
      fetchLocations();
    } catch (err) {
      setLocations(prev => prev.filter(item => item.id !== loc.id));
      if (selectedLocation?.id === loc.id) setSelectedLocation(null);
      notify(`Removed ${loc.name} from view`);
    }
  };

  const handleSaveModal = async (e) => {
    e.preventDefault();
    if (!formState.name.trim()) {
      setFormError('Location name is required.');
      return;
    }
    const lat = Number(formState.latitude);
    const lng = Number(formState.longitude);
    if (!Number.isFinite(lat) || !Number.isFinite(lng)) {
      setFormError('Valid Latitude and Longitude are required.');
      return;
    }

    setSaving(true);
    setFormError('');
    const payload = {
      ...formState,
      name: formState.name.trim(),
      city: (formState.city || formState.district).trim(),
      latitude: lat,
      longitude: lng,
      estimated_duration_mins: Math.max(15, parseInt(formState.estimated_duration_mins, 10) || 90),
      entry_fee_usd: Math.max(0, Number(formState.entry_fee_usd) || 0),
      rating: Math.min(5, Math.max(1, Number(formState.rating) || 4.5)),
      popularity_score: Math.min(10, Math.max(0, Number(formState.popularity_score) || 7.5))
    };

    try {
      if (editingId) {
        await api.put(`/admin/locations/${editingId}`, payload);
        notify(`Updated ${payload.name}`);
      } else {
        await api.post('/admin/locations', payload);
        notify(`Added ${payload.name}`);
      }
      setModalOpen(false);
      fetchLocations();
    } catch (err) {
      if (usingFallback) {
        if (editingId) {
          setLocations(prev => prev.map(l => (l.id === editingId ? { ...l, ...payload } : l)));
        } else {
          setLocations(prev => [{ id: Date.now(), ...payload }, ...prev]);
        }
        setModalOpen(false);
        notify('Saved to local preview (connect MySQL backend to persist)');
      } else {
        setFormError(err.response?.data?.message || 'Failed to save location.');
      }
    } finally {
      setSaving(false);
    }
  };

  // Export CSV (via backend endpoint or local fallback CSV generation)
  const handleExportCSV = async () => {
    try {
      const res = await api.get('/admin/locations/export', {
        params: {
          format: 'csv',
          province: selectedProvince !== 'All Provinces' ? selectedProvince : undefined,
          district: selectedDistrict !== 'All Districts' ? selectedDistrict : undefined
        },
        responseType: 'blob'
      });
      const blob = new Blob([res.data], { type: 'text/csv;charset=utf-8;' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'srilanka_ml_locations.csv';
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      notify('Exported ML dataset CSV!');
    } catch (err) {
      // Client-side fallback CSV export
      const headers = ['id', 'name', 'province', 'district', 'category', 'latitude', 'longitude', 'estimated_duration_mins', 'entry_fee_usd', 'vibe_tags', 'budget_tier', 'requires_own_vehicle', 'popularity_score'];
      const lines = [
        headers.join(','),
        ...locations.map(r => headers.map(h => JSON.stringify(Array.isArray(r[h]) ? r[h].join('|') : (r[h] ?? ''))).join(','))
      ];
      const blob = new Blob([lines.join('\n')], { type: 'text/csv;charset=utf-8;' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'srilanka_ml_locations.csv';
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      notify('Exported filtered locations CSV!');
    }
  };

  const toggleFormArrayItem = (field, item) => {
    setFormState(prev => {
      const list = prev[field] || [];
      if (list.includes(item)) {
        if (list.length === 1) return prev;
        return { ...prev, [field]: list.filter(x => x !== item) };
      }
      return { ...prev, [field]: [...list, item] };
    });
  };

  return (
    <div className="space-y-5">
      
      {/* Toast Alert */}
      <AnimatePresence>
        {toast && (
          <motion.div
            initial={{ opacity: 0, y: -12 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: -12 }}
            className="fixed top-6 right-6 z-[3000] px-4 py-2.5 rounded-xl bg-emerald-600 text-white text-xs font-bold shadow-xl flex items-center gap-2"
          >
            <CheckCircle2 size={15} />
            <span>{toast.msg}</span>
          </motion.div>
        )}
      </AnimatePresence>

      {/* ==================================================================== */}
      {/* 1. TOP KPI & FILTER BAR                                              */}
      {/* ==================================================================== */}
      <div className="bg-white rounded-2xl border border-slate-200 shadow-sm p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <div className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full bg-blue-50 text-blue-700 text-xs font-semibold mb-1">
              <Sparkles size={12} />
              <span>Sri Lanka ML Location Registry</span>
            </div>
            <h1 className="text-xl font-bold text-slate-900">
              Visiting Locations &amp; ML Features
            </h1>
          </div>

          <div className="flex flex-wrap items-center gap-2.5">
            {usingFallback && (
              <span className="px-3 py-1.5 rounded-xl bg-amber-50 border border-amber-200 text-amber-700 text-xs font-semibold">
                Preview Mode (Run Knex Migration &amp; Seed for MySQL)
              </span>
            )}
            <button
              type="button"
              onClick={handleExportCSV}
              className="px-4 py-2.5 rounded-xl bg-slate-100 hover:bg-slate-200 text-slate-700 text-xs font-semibold flex items-center gap-1.5 transition cursor-pointer"
            >
              <Download size={14} />
              <span>Export ML Dataset (CSV)</span>
            </button>
            <button
              type="button"
              onClick={handleOpenAdd}
              className="px-4 py-2.5 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-semibold shadow-sm flex items-center gap-1.5 transition cursor-pointer"
            >
              <Plus size={15} />
              <span>Add Location</span>
            </button>
          </div>
        </div>

        {/* Cascading Province -> District Filters + Search + KPI Summary */}
        <div className="grid grid-cols-1 md:grid-cols-12 gap-3 pt-2 border-t border-slate-100">
          {/* Search Input */}
          <div className="md:col-span-4 relative flex items-center rounded-xl border border-slate-300 bg-slate-50 px-3 py-2 focus-within:ring-2 focus-within:ring-blue-500">
            <Search size={15} className="text-slate-400 mr-2 flex-shrink-0" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search place name, city, district..."
              className="w-full !bg-transparent border-0 p-0 text-xs font-medium text-slate-800 outline-none"
            />
          </div>

          {/* Province Dropdown */}
          <div className="md:col-span-3">
            <select
              value={selectedProvince}
              onChange={(e) => handleProvinceChange(e.target.value)}
              aria-label="Filter by Province"
              className="w-full rounded-xl border border-slate-300 bg-slate-50 px-3 py-2 text-xs font-semibold text-slate-800 outline-none focus:ring-2 focus:ring-blue-500 cursor-pointer"
            >
              <option value="All Provinces">All Provinces (9)</option>
              {SRI_LANKA_PROVINCES.map(prov => (
                <option key={prov} value={prov}>
                  {prov} Province
                </option>
              ))}
            </select>
          </div>

          {/* Cascading District Dropdown */}
          <div className="md:col-span-3">
            <select
              value={selectedDistrict}
              onChange={(e) => {
                setSelectedDistrict(e.target.value);
                setSelectedLocation(null);
              }}
              aria-label="Filter by District"
              className="w-full rounded-xl border border-slate-300 bg-slate-50 px-3 py-2 text-xs font-semibold text-slate-800 outline-none focus:ring-2 focus:ring-blue-500 cursor-pointer"
            >
              <option value="All Districts">
                {selectedProvince === 'All Provinces'
                  ? 'All Districts (25)'
                  : `All ${selectedProvince} Districts (${availableDistricts.length})`}
              </option>
              {availableDistricts.map(dist => (
                <option key={dist} value={dist}>
                  {dist} District
                </option>
              ))}
            </select>
          </div>

          {/* Category Dropdown */}
          <div className="md:col-span-2">
            <select
              value={selectedCategory}
              onChange={(e) => setSelectedCategory(e.target.value)}
              aria-label="Filter by Category"
              className="w-full rounded-xl border border-slate-300 bg-slate-50 px-3 py-2 text-xs font-semibold text-slate-800 outline-none focus:ring-2 focus:ring-blue-500 cursor-pointer"
            >
              <option value="All Categories">All Categories</option>
              {CATEGORY_OPTIONS.map(cat => (
                <option key={cat} value={cat}>{cat}</option>
              ))}
            </select>
          </div>
        </div>

        {/* KPI Counters */}
        <div className="flex flex-wrap items-center gap-3 text-xs text-slate-600 pt-1">
          <span className="px-3 py-1 rounded-lg bg-slate-100 font-semibold">
            Showing <strong>{locations.length}</strong> of <strong>{stats.totalActive || locations.length}</strong> locations
          </span>
          <span className="px-3 py-1 rounded-lg bg-blue-50 text-blue-700 font-semibold">
            9 Provinces • 25 Districts Supported
          </span>
          {selectedLocation && (
            <span className="px-3 py-1 rounded-lg bg-emerald-50 text-emerald-700 font-semibold inline-flex items-center gap-1.5">
              <MapPin size={12} />
              Focused: {selectedLocation.name}
            </span>
          )}
        </div>
      </div>

      {/* ==================================================================== */}
      {/* 2. SPLIT-SCREEN WORKSPACE: LIST + INTERACTIVE LEAFLET MAP            */}
      {/* ==================================================================== */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-stretch">
        
        {/* LEFT PANEL: Scrollable Location Cards (5 cols) */}
        <div className="lg:col-span-5 bg-white rounded-2xl border border-slate-200 shadow-sm flex flex-col h-[640px] overflow-hidden">
          <div className="px-4 py-3 border-b border-slate-100 flex items-center justify-between bg-slate-50/70">
            <span className="text-xs font-bold uppercase tracking-wider text-slate-600">
              Location Directory ({locations.length})
            </span>
            <button
              type="button"
              onClick={fetchLocations}
              className="p-1.5 rounded-lg hover:bg-slate-200/70 text-slate-500 transition cursor-pointer"
              title="Refresh Locations"
            >
              <RefreshCw size={14} className={loading ? 'animate-spin' : ''} />
            </button>
          </div>

          <div className="flex-1 overflow-y-auto p-3.5 space-y-3">
            {loading ? (
              <div className="py-12 text-center text-xs text-slate-400 flex flex-col items-center gap-2">
                <Loader2 size={22} className="animate-spin text-blue-600" />
                <span>Loading Sri Lankan ML locations...</span>
              </div>
            ) : locations.length === 0 ? (
              <div className="py-12 text-center text-xs text-slate-500 space-y-2">
                <p className="font-semibold">No locations match the current filter.</p>
                <button
                  type="button"
                  onClick={() => {
                    setSelectedProvince('All Provinces');
                    setSelectedDistrict('All Districts');
                    setSelectedCategory('All Categories');
                    setSearchQuery('');
                  }}
                  className="text-blue-600 font-bold hover:underline cursor-pointer"
                >
                  Clear all filters
                </button>
              </div>
            ) : (
              locations.map(loc => {
                const isSelected = selectedLocation?.id === loc.id;
                const badgeCls = CATEGORY_BADGE_COLORS[loc.category] || 'bg-slate-100 text-slate-700 border-slate-200';

                return (
                  <div
                    key={loc.id}
                    ref={(el) => { cardRefs.current[loc.id] = el; }}
                    onClick={() => handleSelectLocation(loc, false)}
                    className={`p-3.5 rounded-xl border transition cursor-pointer space-y-2.5 ${
                      isSelected
                        ? 'border-2 border-blue-600 bg-blue-50/50 shadow-sm'
                        : 'border-slate-200 bg-white hover:border-blue-300 hover:bg-slate-50/70'
                    }`}
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <h3 className="text-sm font-bold text-slate-900 leading-snug truncate">
                          {loc.name}
                        </h3>
                        <p className="text-[11px] font-medium text-slate-500 mt-0.5">
                          {loc.province ? `${loc.province} Province` : 'Sri Lanka'} • {loc.district || loc.city} District
                        </p>
                      </div>

                      <span className={`px-2 py-0.5 rounded-md text-[10px] font-bold border flex-shrink-0 ${badgeCls}`}>
                        {loc.category}
                      </span>
                    </div>

                    <div className="flex flex-wrap items-center gap-3 text-[11px] font-semibold text-slate-600">
                      <span className="inline-flex items-center gap-1">
                        <DollarSign size={12} className="text-emerald-600" />
                        {Number(loc.entry_fee_usd) > 0 ? `$${loc.entry_fee_usd}` : 'Free'}
                      </span>
                      <span className="inline-flex items-center gap-1">
                        <Clock size={12} className="text-blue-500" />
                        {loc.estimated_duration_mins || 90} mins
                      </span>
                      <span className="inline-flex items-center gap-1">
                        <Car size={12} className={loc.requires_own_vehicle ? 'text-amber-600' : 'text-slate-400'} />
                        {loc.requires_own_vehicle ? 'Own Vehicle Req.' : 'Easy Transit'}
                      </span>
                      <span className="text-[10px] text-slate-400 ml-auto">
                        {Number(loc.latitude).toFixed(3)}, {Number(loc.longitude).toFixed(3)}
                      </span>
                    </div>

                    {/* ML Vibe Tags */}
                    {Array.isArray(loc.vibe_tags) && loc.vibe_tags.length > 0 && (
                      <div className="flex flex-wrap items-center gap-1.5">
                        {loc.vibe_tags.map(tag => (
                          <span
                            key={tag}
                            className="px-2 py-0.5 rounded-md bg-indigo-50 text-indigo-700 text-[10px] font-semibold"
                          >
                            {tag}
                          </span>
                        ))}
                        <span className="ml-auto text-[10px] font-bold text-slate-400 uppercase">
                          {loc.budget_tier} • {loc.road_accessibility}
                        </span>
                      </div>
                    )}

                    <div className="flex items-center justify-end gap-2 pt-2 border-t border-slate-100">
                      <button
                        type="button"
                        onClick={(e) => handleOpenEdit(e, loc)}
                        className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-slate-100 hover:bg-slate-200 text-slate-700 text-[11px] font-semibold cursor-pointer"
                      >
                        <Edit3 size={11} />
                        <span>Edit</span>
                      </button>
                      <button
                        type="button"
                        onClick={(e) => handleDelete(e, loc)}
                        className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-rose-50 hover:bg-rose-100 text-rose-600 text-[11px] font-semibold cursor-pointer"
                      >
                        <Trash2 size={11} />
                        <span>Delete</span>
                      </button>
                    </div>
                  </div>
                );
              })
            )}
          </div>
        </div>

        {/* RIGHT PANEL: Interactive React-Leaflet Map (isolate z-0, 7 cols) */}
        <div className="lg:col-span-7 relative h-[640px] rounded-2xl overflow-hidden border border-slate-200 shadow-sm isolate z-0">
          <MapContainer
            center={[7.8731, 80.7718]}
            zoom={7}
            minZoom={6}
            maxZoom={16}
            zoomControl={false}
            className="w-full h-full"
            style={{ position: 'absolute', inset: 0 }}
          >
            <TileLayer
              url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
              attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
            />
            <ZoomControl position="topright" />

            <MapSelectionController
              selectedLocation={selectedLocation}
              filteredLocations={locations}
              markerRefs={markerRefs}
            />

            {locations.map(loc => {
              if (!Number.isFinite(Number(loc.latitude)) || !Number.isFinite(Number(loc.longitude))) return null;
              const isSelected = selectedLocation?.id === loc.id;

              return (
                <Marker
                  key={loc.id}
                  position={[Number(loc.latitude), Number(loc.longitude)]}
                  icon={createAdminPinIcon(isSelected, loc.category)}
                  ref={(el) => {
                    if (el) markerRefs.current[loc.id] = el;
                  }}
                  eventHandlers={{
                    click: () => handleSelectLocation(loc, true)
                  }}
                >
                  <Popup>
                    <div className="w-64 font-sans text-slate-800 space-y-2">
                      {loc.image_url && (
                        <img
                          src={loc.image_url}
                          alt={loc.name}
                          className="w-full h-24 object-cover rounded-lg"
                        />
                      )}
                      <div>
                        <div className="flex items-center justify-between gap-2">
                          <span className="text-[10px] font-bold uppercase text-blue-600">
                            {loc.province} • {loc.district}
                          </span>
                          <span className="text-[10px] font-bold text-amber-500 inline-flex items-center gap-0.5">
                            <Star size={10} fill="currentColor" /> {loc.rating}
                          </span>
                        </div>
                        <h4 className="font-bold text-xs text-slate-900 mt-0.5">{loc.name}</h4>
                        {loc.description && (
                          <p className="text-[11px] text-slate-500 mt-1 line-clamp-2">{loc.description}</p>
                        )}
                      </div>

                      <div className="p-2 rounded-lg bg-slate-50 border border-slate-100 text-[10px] space-y-1">
                        <div><strong>Coords:</strong> {Number(loc.latitude).toFixed(4)}, {Number(loc.longitude).toFixed(4)}</div>
                        <div><strong>ML Vibes:</strong> {(loc.vibe_tags || []).join(', ') || 'None'}</div>
                        <div><strong>Partners:</strong> {(loc.ideal_partners || []).join(', ') || 'All'}</div>
                        <div>
                          <strong>Tier:</strong> {loc.budget_tier} | <strong>Access:</strong> {loc.road_accessibility} | <strong>Crowd:</strong> {loc.crowd_level}
                        </div>
                        <div>
                          <strong>Best Time:</strong> {loc.best_time_of_day} | <strong>Popularity:</strong> {loc.popularity_score}/10
                        </div>
                      </div>
                    </div>
                  </Popup>
                </Marker>
              );
            })}
          </MapContainer>
        </div>
      </div>

      {/* ==================================================================== */}
      {/* 3. ADD / EDIT LOCATION MODAL                                         */}
      {/* ==================================================================== */}
      <AnimatePresence>
        {modalOpen && (
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            className="fixed inset-0 z-[2500] flex items-center justify-center p-4 bg-slate-950/60 backdrop-blur-sm"
          >
            <motion.div
              initial={{ scale: 0.95, opacity: 0 }}
              animate={{ scale: 1, opacity: 1 }}
              exit={{ scale: 0.95, opacity: 0 }}
              className="w-full max-w-2xl bg-white rounded-2xl shadow-2xl border border-slate-200 overflow-hidden flex flex-col max-h-[90vh]"
            >
              <div className="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
                <div>
                  <h2 className="text-base font-bold text-slate-900">
                    {editingId ? 'Edit Visiting Location & ML Tags' : 'Add New Sri Lankan Location'}
                  </h2>
                  <p className="text-xs text-slate-500">
                    All fields feed the Smart Plan recommendation &amp; ML dataset.
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => setModalOpen(false)}
                  className="p-2 rounded-xl bg-slate-100 hover:bg-slate-200 text-slate-600 cursor-pointer"
                >
                  <X size={16} />
                </button>
              </div>

              <form onSubmit={handleSaveModal} className="p-6 overflow-y-auto space-y-4">
                {formError && (
                  <div className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-rose-700 text-xs flex items-center gap-2">
                    <AlertCircle size={14} />
                    <span>{formError}</span>
                  </div>
                )}

                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                  <div className="md:col-span-2">
                    <label className="text-xs font-semibold text-slate-700 block mb-1">Location Name *</label>
                    <input
                      type="text"
                      value={formState.name}
                      onChange={(e) => setFormState(p => ({ ...p, name: e.target.value }))}
                      placeholder="e.g. Diyaluma Upper Infinity Pools"
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 outline-none focus:ring-2 focus:ring-blue-500"
                      required
                    />
                  </div>

                  {/* Cascading Province -> District */}
                  <div>
                    <label className="text-xs font-semibold text-slate-700 block mb-1">Province *</label>
                    <select
                      value={formState.province}
                      onChange={(e) => {
                        const newProv = e.target.value;
                        const firstDist = PROVINCE_DISTRICTS[newProv]?.[0] || '';
                        const coords = SRI_LANKA_CITY_COORDS[firstDist];
                        setFormState(p => ({
                          ...p,
                          province: newProv,
                          district: firstDist,
                          city: firstDist,
                          latitude: coords ? String(coords.lat) : p.latitude,
                          longitude: coords ? String(coords.lng) : p.longitude
                        }));
                      }}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 outline-none focus:ring-2 focus:ring-blue-500"
                    >
                      {SRI_LANKA_PROVINCES.map(pr => (
                        <option key={pr} value={pr}>{pr}</option>
                      ))}
                    </select>
                  </div>

                  <div>
                    <label className="text-xs font-semibold text-slate-700 block mb-1">District *</label>
                    <select
                      value={formState.district}
                      onChange={(e) => {
                        const dist = e.target.value;
                        const coords = SRI_LANKA_CITY_COORDS[dist];
                        setFormState(p => ({
                          ...p,
                          district: dist,
                          city: dist,
                          latitude: coords ? String(coords.lat) : p.latitude,
                          longitude: coords ? String(coords.lng) : p.longitude
                        }));
                      }}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 outline-none focus:ring-2 focus:ring-blue-500"
                    >
                      {modalDistrictOptions.map(d => (
                        <option key={d} value={d}>{d}</option>
                      ))}
                    </select>
                  </div>

                  <div>
                    <label className="text-xs font-semibold text-slate-700 block mb-1">Category</label>
                    <select
                      value={formState.category}
                      onChange={(e) => setFormState(p => ({ ...p, category: e.target.value }))}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 outline-none focus:ring-2 focus:ring-blue-500"
                    >
                      {CATEGORY_OPTIONS.map(c => <option key={c} value={c}>{c}</option>)}
                    </select>
                  </div>

                  <div>
                    <label className="text-xs font-semibold text-slate-700 block mb-1">Town / City</label>
                    <input
                      type="text"
                      value={formState.city}
                      onChange={(e) => setFormState(p => ({ ...p, city: e.target.value }))}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 outline-none focus:ring-2 focus:ring-blue-500"
                    />
                  </div>

                  <div>
                    <label className="text-xs font-semibold text-slate-700 block mb-1">Latitude *</label>
                    <input
                      type="number"
                      step="any"
                      value={formState.latitude}
                      onChange={(e) => setFormState(p => ({ ...p, latitude: e.target.value }))}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 outline-none focus:ring-2 focus:ring-blue-500"
                    />
                  </div>

                  <div>
                    <label className="text-xs font-semibold text-slate-700 block mb-1">Longitude *</label>
                    <input
                      type="number"
                      step="any"
                      value={formState.longitude}
                      onChange={(e) => setFormState(p => ({ ...p, longitude: e.target.value }))}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 outline-none focus:ring-2 focus:ring-blue-500"
                    />
                  </div>
                </div>

                {/* Click on map to pick Lat/Lng helper */}
                <div className="space-y-1.5">
                  <span className="text-[11px] font-semibold text-slate-500 block">
                    Click anywhere on the mini map to set Latitude / Longitude:
                  </span>
                  <div className="relative h-40 w-full rounded-xl overflow-hidden border border-slate-200 isolate z-0">
                    <MapContainer
                      center={[Number(formState.latitude) || 7.2906, Number(formState.longitude) || 80.6337]}
                      zoom={9}
                      className="w-full h-full"
                    >
                      <TileLayer url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png" />
                      <ModalMapClickPicker
                        position={
                          Number.isFinite(Number(formState.latitude)) && Number.isFinite(Number(formState.longitude))
                            ? [Number(formState.latitude), Number(formState.longitude)]
                            : null
                        }
                        onPick={(lat, lng) =>
                          setFormState(p => ({ ...p, latitude: String(lat), longitude: String(lng) }))
                        }
                      />
                    </MapContainer>
                  </div>
                </div>

                {/* Numeric & Enum ML Attributes */}
                <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
                  <div>
                    <label className="text-xs font-semibold text-slate-700 block mb-1">Duration (mins)</label>
                    <input
                      type="number"
                      value={formState.estimated_duration_mins}
                      onChange={(e) => setFormState(p => ({ ...p, estimated_duration_mins: e.target.value }))}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs text-slate-900"
                    />
                  </div>
                  <div>
                    <label className="text-xs font-semibold text-slate-700 block mb-1">Entry Fee ($)</label>
                    <input
                      type="number"
                      step="0.5"
                      value={formState.entry_fee_usd}
                      onChange={(e) => setFormState(p => ({ ...p, entry_fee_usd: e.target.value }))}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs text-slate-900"
                    />
                  </div>
                  <div>
                    <label className="text-xs font-semibold text-slate-700 block mb-1">Budget Tier</label>
                    <select
                      value={formState.budget_tier}
                      onChange={(e) => setFormState(p => ({ ...p, budget_tier: e.target.value }))}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs text-slate-900"
                    >
                      {BUDGET_TIERS.map(t => <option key={t} value={t}>{t}</option>)}
                    </select>
                  </div>
                  <div>
                    <label className="text-xs font-semibold text-slate-700 block mb-1">Popularity (0–10)</label>
                    <input
                      type="number"
                      step="0.1"
                      min="0"
                      max="10"
                      value={formState.popularity_score}
                      onChange={(e) => setFormState(p => ({ ...p, popularity_score: e.target.value }))}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs text-slate-900"
                    />
                  </div>
                  <div>
                    <label className="text-xs font-semibold text-slate-700 block mb-1">Road Access</label>
                    <select
                      value={formState.road_accessibility}
                      onChange={(e) => setFormState(p => ({ ...p, road_accessibility: e.target.value }))}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs text-slate-900"
                    >
                      {ACCESSIBILITY_OPTIONS.map(o => <option key={o} value={o}>{o}</option>)}
                    </select>
                  </div>
                  <div>
                    <label className="text-xs font-semibold text-slate-700 block mb-1">Best Time</label>
                    <select
                      value={formState.best_time_of_day}
                      onChange={(e) => setFormState(p => ({ ...p, best_time_of_day: e.target.value }))}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs text-slate-900"
                    >
                      {TIME_OF_DAY_OPTIONS.map(o => <option key={o} value={o}>{o}</option>)}
                    </select>
                  </div>
                  <div>
                    <label className="text-xs font-semibold text-slate-700 block mb-1">Crowd Level</label>
                    <select
                      value={formState.crowd_level}
                      onChange={(e) => setFormState(p => ({ ...p, crowd_level: e.target.value }))}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs text-slate-900"
                    >
                      {CROWD_OPTIONS.map(o => <option key={o} value={o}>{o}</option>)}
                    </select>
                  </div>
                  <div className="flex items-end pb-1">
                    <label className="inline-flex items-center gap-2 text-xs font-semibold text-slate-700 cursor-pointer">
                      <input
                        type="checkbox"
                        checked={formState.requires_own_vehicle}
                        onChange={(e) => setFormState(p => ({ ...p, requires_own_vehicle: e.target.checked }))}
                        className="rounded border-slate-300 text-blue-600"
                      />
                      <span>Requires Vehicle</span>
                    </label>
                  </div>
                </div>

                {/* Vibe Tags & Ideal Partners */}
                <div className="space-y-2">
                  <span className="text-xs font-semibold text-slate-700 block">ML Vibe Tags</span>
                  <div className="flex flex-wrap gap-1.5">
                    {VIBE_TAG_OPTIONS.map(v => {
                      const active = formState.vibe_tags.includes(v);
                      return (
                        <button
                          key={v}
                          type="button"
                          onClick={() => toggleFormArrayItem('vibe_tags', v)}
                          className={`px-3 py-1 rounded-lg text-xs font-semibold border cursor-pointer ${
                            active ? 'bg-blue-600 text-white border-blue-600' : 'bg-slate-50 text-slate-700 border-slate-200'
                          }`}
                        >
                          {v}
                        </button>
                      );
                    })}
                  </div>
                </div>

                <div className="space-y-2">
                  <span className="text-xs font-semibold text-slate-700 block">Ideal Partners</span>
                  <div className="flex flex-wrap gap-1.5">
                    {PARTNER_OPTIONS.map(pt => {
                      const active = formState.ideal_partners.includes(pt);
                      return (
                        <button
                          key={pt}
                          type="button"
                          onClick={() => toggleFormArrayItem('ideal_partners', pt)}
                          className={`px-3 py-1 rounded-lg text-xs font-semibold border cursor-pointer ${
                            active ? 'bg-indigo-600 text-white border-indigo-600' : 'bg-slate-50 text-slate-700 border-slate-200'
                          }`}
                        >
                          {pt}
                        </button>
                      );
                    })}
                  </div>
                </div>

                <div>
                  <label className="text-xs font-semibold text-slate-700 block mb-1">Description</label>
                  <textarea
                    rows={2}
                    value={formState.description}
                    onChange={(e) => setFormState(p => ({ ...p, description: e.target.value }))}
                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs text-slate-900 outline-none focus:ring-2 focus:ring-blue-500"
                  />
                </div>

                <div className="flex items-center justify-end gap-2.5 pt-2 border-t border-slate-100">
                  <button
                    type="button"
                    onClick={() => setModalOpen(false)}
                    className="px-4 py-2 rounded-xl bg-slate-100 hover:bg-slate-200 text-slate-700 text-xs font-semibold cursor-pointer"
                  >
                    Cancel
                  </button>
                  <button
                    type="submit"
                    disabled={saving}
                    className="px-5 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-semibold shadow-sm cursor-pointer disabled:opacity-60"
                  >
                    {saving ? 'Saving...' : editingId ? 'Save Changes' : 'Create Location'}
                  </button>
                </div>
              </form>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
}
