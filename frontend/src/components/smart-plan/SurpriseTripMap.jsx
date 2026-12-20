import React, { useEffect, useMemo, useState } from 'react';
import {
  MapContainer,
  TileLayer,
  Marker,
  Popup,
  Polyline,
  ZoomControl,
  useMap
} from 'react-leaflet';
import 'leaflet/dist/leaflet.css';
import L from 'leaflet';
// Marker images are bundled from the leaflet package instead of fetched from a CDN.
import markerIcon2x from 'leaflet/dist/images/marker-icon-2x.png';
import markerIcon from 'leaflet/dist/images/marker-icon.png';
import markerShadow from 'leaflet/dist/images/marker-shadow.png';
import { Star, Clock, DollarSign, BedDouble, Navigation, Flag } from 'lucide-react';
import { useTheme } from '../../context/ThemeContext';

// Fix default Leaflet marker assets for Vite
delete L.Icon.Default.prototype._getIconUrl;
L.Icon.Default.mergeOptions({
  iconRetinaUrl: markerIcon2x,
  iconUrl: markerIcon,
  shadowUrl: markerShadow
});

const INITIAL_SRILANKA_CENTER = [7.8731, 79.95];
const INITIAL_SRILANKA_ZOOM = 8;
const SRI_LANKA_BOUNDS = [
  [5.85, 79.4],
  [9.9, 82.0]
];

// ============================================================================
// CUSTOM COLOR-CODED MARKER ICONS
// ============================================================================
function createStartPinIcon(isRoundTrip = false) {
  return L.divIcon({
    className: 'aurelia-start-div-icon',
    html: `
      <div style="
        display: inline-flex;
        align-items: center;
        gap: 5px;
        background: linear-gradient(135deg, #10b981 0%, #059669 100%);
        color: #ffffff;
        padding: 5px 10px;
        border-radius: 9999px;
        border: 2.5px solid #ffffff;
        box-shadow: 0 8px 18px rgba(16, 185, 129, 0.45);
        font-family: ui-sans-serif, system-ui, sans-serif;
        font-size: 11px;
        font-weight: 800;
        white-space: nowrap;
        transform: translate(-50%, -50%);
        cursor: pointer;
      ">
        <span style="width: 7px; height: 7px; border-radius: 50%; background: #ffffff;"></span>
        <span>${isRoundTrip ? 'Start / Return' : 'Start'}</span>
      </div>
    `,
    iconSize: [0, 0],
    iconAnchor: [0, 0]
  });
}

function createEndPinIcon() {
  return L.divIcon({
    className: 'aurelia-end-div-icon',
    html: `
      <div style="
        display: inline-flex;
        align-items: center;
        gap: 5px;
        background: linear-gradient(135deg, #ef4444 0%, #dc2626 100%);
        color: #ffffff;
        padding: 5px 10px;
        border-radius: 9999px;
        border: 2.5px solid #ffffff;
        box-shadow: 0 8px 18px rgba(239, 68, 68, 0.45);
        font-family: ui-sans-serif, system-ui, sans-serif;
        font-size: 11px;
        font-weight: 800;
        white-space: nowrap;
        transform: translate(-50%, -50%);
        cursor: pointer;
      ">
        <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">
          <path d="M4 15s1-1 4-1 5 2 8 2 4-1 4-1V3s-1 1-4 1-5-2-8-2-4 1-4 1z"></path>
          <line x1="4" y1="22" x2="4" y2="15"></line>
        </svg>
        <span>End</span>
      </div>
    `,
    iconSize: [0, 0],
    iconAnchor: [0, 0]
  });
}

function createHotelPinIcon(dayNumber, isFocused = false) {
  const ring = isFocused ? '0 0 0 6px rgba(37, 99, 235, 0.3), ' : '';
  return L.divIcon({
    className: 'aurelia-hotel-div-icon',
    html: `
      <div style="
        display: inline-flex;
        align-items: center;
        gap: 5px;
        background: #2563eb;
        color: #ffffff;
        padding: 5px 10px;
        border-radius: 9999px;
        border: 2.5px solid #ffffff;
        box-shadow: ${ring}0 6px 14px rgba(37, 99, 235, 0.35);
        font-family: ui-sans-serif, system-ui, sans-serif;
        font-size: 11px;
        font-weight: 700;
        white-space: nowrap;
        transform: translate(-50%, -50%) scale(${isFocused ? 1.12 : 1});
        transition: transform 0.2s ease;
        cursor: pointer;
      ">
        <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">
          <path d="M2 20v-8a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v8"></path>
          <path d="M4 10V6a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v4"></path>
          <path d="M12 4v6"></path>
          <path d="M2 18h20"></path>
        </svg>
        <span>D${dayNumber}</span>
      </div>
    `,
    iconSize: [0, 0],
    iconAnchor: [0, 0]
  });
}

function createPlacePinIcon(orderNumber, isFocused = false) {
  const ring = isFocused ? '0 0 0 6px rgba(249, 115, 22, 0.35), ' : '';
  return L.divIcon({
    className: 'aurelia-place-div-icon',
    html: `
      <div style="
        width: 30px;
        height: 30px;
        border-radius: 9999px;
        background: linear-gradient(135deg, #f97316 0%, #f43f5e 100%);
        color: #ffffff;
        display: flex;
        align-items: center;
        justify-content: center;
        border: 2.5px solid #ffffff;
        box-shadow: ${ring}0 8px 18px rgba(249, 115, 22, 0.45);
        font-family: ui-sans-serif, system-ui, sans-serif;
        font-size: 12px;
        font-weight: 900;
        transform: translate(-50%, -50%) scale(${isFocused ? 1.15 : 1});
        transition: transform 0.2s ease;
        cursor: pointer;
      ">
        ${orderNumber}
      </div>
    `,
    iconSize: [0, 0],
    iconAnchor: [0, 0]
  });
}

// ============================================================================
// CAMERA CONTROLLER
// ============================================================================
function MapCameraController({ allRoutePoints, hasLeftOverlay, focusedStop, defaultCenter, defaultZoom }) {
  const map = useMap();
  const [isVisible, setIsVisible] = useState(false);

  // On phones the map starts inside a hidden tab. Leaflet can't move a map without a size (it
  // throws), so the camera waits until the map is shown.
  useEffect(() => {
    const container = map.getContainer();
    const observer = new ResizeObserver(() => {
      map.invalidateSize({ animate: false });
      setIsVisible(container.clientWidth > 0 && container.clientHeight > 0);
    });
    observer.observe(container);
    return () => observer.disconnect();
  }, [map]);

  useEffect(() => {
    if (!isVisible) return;
    const isDesktop = typeof window !== 'undefined' && window.innerWidth >= 768;

    if (!allRoutePoints || allRoutePoints.length === 0) {
      if (hasLeftOverlay && isDesktop) {
        map.flyToBounds(SRI_LANKA_BOUNDS, {
          paddingTopLeft: [450, 40],
          paddingBottomRight: [40, 40],
          maxZoom: 8,
          animate: true,
          duration: 1.0
        });
      } else {
        map.flyTo(defaultCenter, defaultZoom, { animate: true, duration: 1.0 });
      }
      return;
    }

    if (allRoutePoints.length === 1) {
      map.flyTo(allRoutePoints[0], 13, { animate: true, duration: 1.2 });
      return;
    }

    const bounds = L.latLngBounds(allRoutePoints);
    map.flyToBounds(bounds, {
      paddingTopLeft: hasLeftOverlay && isDesktop ? [450, 40] : [45, 45],
      paddingBottomRight: [45, 45],
      maxZoom: 13,
      animate: true,
      duration: 1.25
    });
  }, [allRoutePoints, hasLeftOverlay, defaultCenter, defaultZoom, map, isVisible]);

  useEffect(() => {
    if (isVisible && focusedStop && Number.isFinite(Number(focusedStop.lat)) && Number.isFinite(Number(focusedStop.lng))) {
      map.flyTo([Number(focusedStop.lat), Number(focusedStop.lng)], 14, {
        animate: true,
        duration: 0.9
      });
    }
  }, [focusedStop, map, isVisible]);

  return null;
}

// ============================================================================
// MAIN MAP COMPONENT (`SurpriseTripMap.jsx`)
// ============================================================================
export default function SurpriseTripMap({
  trip = null,
  hasLeftOverlay = true,
  focusedStop = null,
  defaultCenter = INITIAL_SRILANKA_CENTER,
  defaultZoom = INITIAL_SRILANKA_ZOOM
}) {
  const { theme } = useTheme();
  const isDarkMode = theme === 'dark';

  const { orderedStops, polylinePositions, startCoords, endCoords, isRoundTrip } = useMemo(() => {
    if (!trip || !Array.isArray(trip.days)) {
      return {
        orderedStops: [],
        polylinePositions: [],
        startCoords: null,
        endCoords: null,
        isRoundTrip: true
      };
    }

    const flat = [];
    let placeCounter = 0;

    trip.days.forEach(day => {
      (day.stops || []).forEach((stop, idx) => {
        if (!Number.isFinite(Number(stop.lat)) || !Number.isFinite(Number(stop.lng))) return;
        const isPlace = stop.type === 'place';
        if (isPlace) placeCounter += 1;

        flat.push({
          ...stop,
          dayNumber: stop.dayNumber || day.dayNumber,
          visitSequence: isPlace ? placeCounter : null,
          flatKey: stop.uid || `${stop.id || idx}-d${day.dayNumber}-${idx}`
        });
      });
    });

    const sCoords =
      trip.startCoords && Number.isFinite(Number(trip.startCoords.lat))
        ? [Number(trip.startCoords.lat), Number(trip.startCoords.lng)]
        : null;
    const eCoords =
      trip.endCoords && Number.isFinite(Number(trip.endCoords.lat))
        ? [Number(trip.endCoords.lat), Number(trip.endCoords.lng)]
        : sCoords;

    const roundTrip =
      typeof trip.isRoundTrip === 'boolean'
        ? trip.isRoundTrip
        : !trip.endLocation || (trip.startLocation || '').toLowerCase() === (trip.endLocation || '').toLowerCase();

    const line = [];
    if (sCoords) line.push(sCoords);
    flat.forEach(s => line.push([Number(s.lat), Number(s.lng)]));
    if (eCoords) line.push(eCoords);

    return {
      orderedStops: flat,
      polylinePositions: line,
      startCoords: sCoords,
      endCoords: eCoords,
      isRoundTrip: roundTrip
    };
  }, [trip]);

  return (
    <div className="absolute inset-0 z-0 isolate w-full h-full">
      <MapContainer
        center={defaultCenter}
        zoom={defaultZoom}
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

        <MapCameraController
          allRoutePoints={polylinePositions}
          hasLeftOverlay={hasLeftOverlay}
          focusedStop={focusedStop}
          defaultCenter={defaultCenter}
          defaultZoom={defaultZoom}
        />

        {/* Straight Ordered Connecting Polyline: Start -> Stops -> End */}
        {polylinePositions.length >= 2 && (
          <Polyline
            positions={polylinePositions}
            pathOptions={{
              color: '#2563eb',
              weight: 3.5,
              opacity: 0.85,
              dashArray: '8 8'
            }}
          />
        )}

        {/* Green Start Pin */}
        {startCoords && (
          <Marker position={startCoords} icon={createStartPinIcon(isRoundTrip)}>
            <Popup className="aurelia-clean-popup">
              <div className="w-48 font-sans text-slate-800 space-y-1">
                <span className="inline-flex items-center gap-1 text-[10px] font-black uppercase text-emerald-600">
                  <Navigation size={11} />
                  {isRoundTrip ? 'Start & Return Point' : 'Start Location'}
                </span>
                <h4 className="font-bold text-xs text-slate-900">
                  {trip.startLocation || 'Colombo'}
                </h4>
                {isRoundTrip && (
                  <p className="text-[11px] text-slate-500">
                    Round Trip — route returns here at the end of your journey.
                  </p>
                )}
              </div>
            </Popup>
          </Marker>
        )}

        {/* Red End Pin (only separate when End != Start) */}
        {endCoords && !isRoundTrip && (
          <Marker position={endCoords} icon={createEndPinIcon()}>
            <Popup className="aurelia-clean-popup">
              <div className="w-44 font-sans text-slate-800 space-y-1">
                <span className="inline-flex items-center gap-1 text-[10px] font-black uppercase text-rose-600">
                  <Flag size={11} />
                  End Destination
                </span>
                <h4 className="font-bold text-xs text-slate-900">
                  {trip.endLocation}
                </h4>
              </div>
            </Popup>
          </Marker>
        )}

        {/* Color-Coded Stops: Purple Hotels + Orange Numbered Visiting Places */}
        {orderedStops.map((stop) => {
          const isHotel = stop.type === 'hotel';
          const isFocused =
            focusedStop &&
            (focusedStop.uid === stop.uid ||
              (focusedStop.id && focusedStop.id === stop.id && focusedStop.dayNumber === stop.dayNumber));
          const icon = isHotel
            ? createHotelPinIcon(stop.dayNumber, isFocused)
            : createPlacePinIcon(stop.visitSequence, isFocused);

          return (
            <Marker
              key={stop.flatKey}
              position={[Number(stop.lat), Number(stop.lng)]}
              icon={icon}
            >
              <Popup className="aurelia-clean-popup">
                <div className="w-56 font-sans text-slate-800 space-y-2">
                  {stop.image && (
                    <div className="relative h-24 w-full rounded-lg overflow-hidden">
                      <img
                        src={stop.image}
                        alt={stop.name}
                        className="w-full h-full object-cover"
                      />
                      <span
                        className={`absolute top-1.5 left-1.5 px-2 py-0.5 rounded-md text-[10px] font-bold uppercase text-white shadow-sm ${
                          isHotel ? 'bg-blue-600' : 'bg-slate-900'
                        }`}
                      >
                        {isHotel ? `Day ${stop.dayNumber} Stay` : `Stop #${stop.visitSequence} • Day ${stop.dayNumber}`}
                      </span>
                    </div>
                  )}

                  <div>
                    <h4 className="font-bold text-xs text-slate-900 leading-snug">
                      {stop.name}
                    </h4>
                    <p className="text-[11px] text-slate-500 mt-0.5">
                      {isHotel ? stop.address : stop.category}
                    </p>
                    {stop.weatherBadge && (
                      <span className="inline-block mt-1 px-2 py-0.5 rounded-md bg-sky-50 text-sky-700 border border-sky-200 text-[10px] font-bold">
                        {stop.weatherBadge}
                      </span>
                    )}
                  </div>

                  <div className="flex items-center justify-between text-[11px] font-semibold pt-1.5 border-t border-slate-100 text-slate-600">
                    <span className="inline-flex items-center gap-1">
                      <DollarSign size={12} className="text-emerald-600" />
                      {isHotel
                        ? `$${stop.pricePerNight ?? stop.cost}/night`
                        : Number(stop.cost) > 0
                          ? `$${stop.cost}`
                          : 'Free Entry'}
                    </span>
                    {stop.duration && !isHotel && (
                      <span className="inline-flex items-center gap-1">
                        <Clock size={11} className="text-blue-500" />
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
                </div>
              </Popup>
            </Marker>
          );
        })}
      </MapContainer>

      {isDarkMode && (
        <div className="pointer-events-none absolute inset-0 z-[1] bg-slate-950/25" />
      )}

      {/* Floating Bottom-Right Map Legend */}
      {trip && polylinePositions.length > 0 && (
        <div className="absolute bottom-4 right-4 z-[450] bg-white/90 dark:bg-slate-900/90 backdrop-blur-md border border-slate-200/80 dark:border-slate-700/70 rounded-xl shadow-lg px-3.5 py-2.5 flex flex-wrap items-center gap-3 text-[11px] font-bold text-slate-700 dark:text-slate-200 pointer-events-auto">
          <div className="flex items-center gap-1.5">
            <span className="w-3.5 h-3.5 rounded-full bg-emerald-500 border border-white shadow-2xs inline-block" />
            <span>Start</span>
          </div>
          <div className="flex items-center gap-1.5">
            <span className="w-5 h-5 rounded-full bg-gradient-to-br from-orange-500 to-rose-500 text-white flex items-center justify-center text-[10px] font-black shadow-2xs">
              1
            </span>
            <span>Place</span>
          </div>
          <div className="flex items-center gap-1.5">
            <span className="w-5 h-5 rounded-full bg-blue-600 text-white flex items-center justify-center shadow-2xs">
              <BedDouble size={11} />
            </span>
            <span>Hotel</span>
          </div>
          {!isRoundTrip && (
            <div className="flex items-center gap-1.5">
              <span className="w-3.5 h-3.5 rounded-full bg-rose-500 border border-white shadow-2xs inline-block" />
              <span>End</span>
            </div>
          )}
          <div className="flex items-center gap-1.5">
            <span className="w-5 border-t-2 border-dashed border-blue-600 inline-block" />
            <span>Route</span>
          </div>
        </div>
      )}
    </div>
  );
}
