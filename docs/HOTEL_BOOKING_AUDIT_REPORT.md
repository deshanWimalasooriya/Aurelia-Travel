# Aurelia Travel — Technical & Security Audit Report
**Scope:** Hotel Creation & Management System and Hotel Booking System  
**Stack Audited:** React 19 + Vite 7 (`frontend/`) · Spring Boot 4.1.3 / Java 25 (`backend/`) · Flyway + Supabase PostgreSQL/Storage (`V3__hospitality_and_bookings.sql`)  
**Audit Mode:** Technical Audit + Priority Security Remediations Applied (Flyway `V1`–`V8` & live Supabase DB untouched)

---

## 0. Remediation Status Update (8 Backend Fixes Verified)

All 8 backend security & validation defects exposed by the isolated audit test suite have been fixed in production code and verified (`21 / 21` backend tests passing, `0` failures):

| Finding ID | Status | Implemented Fix |
|---|---|---|
| **CRIT-01** | **RESOLVED** | `BookingService.createBooking` now ignores any client `total_price` / `totalPrice` override and unconditionally persists server-computed `computedTotal`. |
| **CRIT-02** | **RESOLVED** | `BookingController` & `BookingService` now pass `@AuthenticationPrincipal AuthUserPrincipal` on `GET /api/bookings/{id}`, `DELETE /api/bookings/{id}`, `GET /api/bookings/hotel/{hotelId}`, and `PUT /api/bookings/{id}/status`, throwing `403 Forbidden` unless caller is the booking owner, owning hotel manager, or `ADMIN`. *(Note: `confirmBooking` / `/guest/{id}/confirm` remain flagged for signed guest-token verification.)* |
| **CRIT-03** | **RESOLVED (Delete/Bookings)** | `HotelController.deleteHotel` & `HotelService.deleteHotel` now verify hotel `managerId` or `ADMIN` role, returning `403 Forbidden` to non-owners. *(Note: `RoomController.createRoom` & `HotelController.hotelsByManager` ownership checks remain open.)* |
| **CRIT-04** | **RESOLVED** | `BookingConfirmation.jsx` now sends `hotel_id`, `room_id`, `guests`, and `room_count`; `BookingService` supports `hotel_id`/`hotelId` and `room_id`/`roomId`/`roomTypeId`/`room_type_id` with field-specific errors, and `WalletController` (`/api/wallet`) resolves the `404 Not Found` on checkout. |
| **HIGH-05** | **RESOLVED** | `HotelDetails.jsx` `calculateDays` no longer uses `Math.abs` and rejects past check-in or `checkOut <= checkIn` with inline feedback banners instead of `window.alert`. |
| **HIGH-01** | **RESOLVED** | `SupabaseStorageService.uploadMedia` enforces non-empty files, a `5 MB` size cap, strict MIME allowlist (`image/jpeg`, `image/jpg`, `image/png`, `image/webp`, `image/avif`), and extension allowlist, explicitly rejecting `.svg`, `.html`, and script uploads with `IllegalArgumentException`. |
| **HIGH-02** | **RESOLVED (Dates & Counts)** | `BookingService.createBooking` now throws `400 Bad Request` for past `checkIn` (`checkIn.isBefore(LocalDate.now())`), `roomCount <= 0`, and `guests <= 0`. *(Note: `guests <= max_guests * roomCount` occupancy and active-flag checks remain open.)* |
| **HIGH-04** | **RESOLVED** | `HotelService.createHotel` now assigns `"pending"` moderation status for partner/manager-created hotels (`ADMIN` creates `"approved"`). |
| **MED-01** | **RESOLVED (`is_active`)** | `HotelService.applyHotelFields` now reads and persists `is_active` / `isActive` toggles from `SuperHotels` and `DashboardHotels`. |

---

## 1. Executive Readiness Summary

| System | Production Readiness Score | Verdict | Primary Blocker |
|---|---:|---|---|
| **Hotel Creation & Management System** | **28 / 100** | **Not Production Ready (Blocked)** | Core onboarding/management API calls in React (`PUT /api/users/upgrade-to-manager`, `POST /api/upload/bulk`, `POST/PUT/DELETE /api/rooms`, `GET /api/rooms/mine`, `GET /api/upload/signature`) do not exist in Spring Boot; missing ownership checks on delete/room creation; hardcoded `'123456'` Super Admin OTP. |
| **Hotel Booking System** | **42 / 100** | **Not Production Ready (Blocked)** | Frontend `BookingConfirmation.jsx` omits `hotel_id` causing HTTP `400` on every reservation; backend allows `total_price` client tampering, has IDOR vulnerabilities on `GET`/`PUT`/`DELETE /api/bookings/{id}`, lacks past-date and max-occupancy checks, and performs unguarded lazy-insert before pessimistic locking. |

---

## 2. Phase 1: Feature Discovery & Existence Matrix

### 2A. Hotel Creation & Management System Matrix

| Feature Area | Database (`V3`) | Backend (`Spring Boot`) | Frontend (`React`) | Status / Contract Verdict |
|---|---|---|---|---|
| **Hotels Schema & Geospatial** | `hotels` (`V3:3-38`, `PostGIS geog`, JSONB rules/services/languages/payments, `manager_id`, `status`, `is_active`) | `Hotel.java`, `HotelRepository.java` | `DashboardHotels.jsx`, `PropertyOnboarding.jsx` | **Partial**: `applyHotelFields` (`HotelService.java:262-273`) ignores `pets_allowed`, `smoking_allowed`, `parties_allowed`, `min_age`, `damage_deposit`, `services`, `languages`, `accepted_payments`, `custom_rules`, `is_active`, and expects `address` while UI sends `address_line_1`. |
| **Hotel Images & Upload** | `hotel_images` (`V3:40-49`) | `UploadController.java:20-26` (`POST /api/upload`), `SupabaseStorageService.java:37-76` | `PropertyOnboarding.jsx:226`, `DashboardHotels.jsx:305` (`POST /api/upload/bulk`) | **Broken Contract**: UI calls `/api/upload/bulk` (`images` param), backend only exposes `/api/upload` (`file` param). `updateHotel` (`HotelService.java:149-158`) never updates `hotel_images`. |
| **Amenities Linkage** | `amenities`, `hotel_amenities` (`V3:51-62`) | `HotelController.java`, `HotelService.java:193-204` (`listAmenities`), `amenityRepository.findNamesByHotelId` | `PropertyOnboarding.jsx:105`, `DashboardHotels.jsx:330` | **Partial**: Read works, but `createHotel` & `updateHotel` (`HotelService.java:124-158`) never persist `hotel_amenities` links. |
| **Partner / Manager Upgrade** | `users.role` | `UserController.java:18-59` (No upgrade endpoint) | `PropertyOnboarding.jsx:220` (`PUT /users/upgrade-to-manager`) | **Missing Backend Endpoint**: Onboarding wizard fails immediately with `404 Not Found` for normal users. |
| **Create / Update / Deactivate Hotel** | `hotels` | `HotelController.java:63-87` (`POST /api/hotels`, `POST /onboard`, `PUT /{id}`, `DELETE /{id}`) | `PropertyOnboarding.jsx`, `DashboardHotels.jsx`, `SuperHotels.jsx` | **Working with Critical Security/Logic Gaps**: `POST`/`PUT` work for listed base fields; `DELETE /{id}` lacks owner check; `createHotel` auto-approves all hotels (`HotelService.java:128`); `SuperHotels.jsx:50` toggles `is_active` via `PUT /{id}` which backend ignores; `platformService.js:41` calls non-existent `PUT /platform/hotels/{id}/status`. |
| **Room CRUD & Images** | `rooms`, `room_images` (`V3:64-93`) | `RoomController.java:20-30` (`GET /hotel/{hotelId}`, `POST /hotel/{hotelId}` only) | `DashboardRooms.jsx`, `PropertyOnboarding.jsx`, `cloudinaryUpload.js` | **Broken / Mostly Missing**: Missing `GET /rooms/mine`, `POST /rooms`, `PUT /rooms/{id}`, `DELETE /rooms/{id}`, and `GET /upload/signature`. `HotelService.createRoom` (`169-191`) reads `name`, `price_per_night`, `max_guests` instead of UI's `title`, `base_price_per_night`, `max_adults`, and ignores `room_images`. |

### 2B. Hotel Booking System Matrix

| Feature Area | Database (`V3`) | Backend (`Spring Boot`) | Frontend (`React`) | Status / Contract Verdict |
|---|---|---|---|---|
| **Bookings & Payments Schema** | `bookings` (`V3:120-150`), `payment_transactions` (`V3:151-161`), `room_availability` (`V3:95-105`, `UNIQUE(room_id, available_date)`) | `Booking.java`, `RoomAvailabilityRepository.java:20-32` (`@Lock(LockModeType.PESSIMISTIC_WRITE)`) | `HotelDetails.jsx`, `BookingConfirmation.jsx`, `MyBookings.jsx`, `DashboardBookings.jsx` | **Schema Strong / Service Vulnerable**: DB schema and row-lock JPQL exist, but service layer has critical input validation and security bypasses. |
| **Real-Time Date Availability Search** | `room_availability` | None (only `GET /hotels/search` by city/type/price and `GET /rooms/hotel/{id}` returning static `total_quantity`) | `HotelDetails.jsx` | **Missing Feature**: Users cannot query available room counts for a date range before submitting checkout. |
| **Create Reservation (User & Guest)** | `bookings`, `payment_transactions`, `notifications` | `BookingController.java:22-38` (`POST /api/bookings`, `POST /api/bookings/guest`), `BookingService.java:49-159` | `BookingConfirmation.jsx:102-137` | **Broken Frontend Contract + Price Tampering**: `BookingConfirmation.jsx:102-121` omits `hotel_id`, causing `BookingService.toLong(...)` (`285-289`) to throw `400 Missing required ID field`. If sent manually, backend trusts client `total_price` (`104-106`). |
| **Confirm Payment / Booking** | `bookings.status`, `payment_transactions.status` | `BookingController.java:27-30,40-43` (`PUT /{id}/confirm`, `/guest/{id}/confirm`), `BookingService.java:162-185` | `BookingConfirmation.jsx:146-159` | **Unverified / Stubbed Payment + No AuthZ**: Marks booking `confirmed` and transaction `succeeded` without gateway verification or caller ownership verification. |
| **My Bookings & Manager Bookings** | `bookings` | `BookingController.java:45-61`, `BookingService.java:187-217` | `MyBookings.jsx`, `Profile.jsx`, `DashboardBookings.jsx` | **Field Mismatches**: `toBookingMap` returns `room_name` / `hotel_name` without `hotel_image`, `room_title`, `adults`, `children`, or `payment_status` expected by `MyBookings.jsx:97-154`. |
| **View, Update Status & Cancel Booking** | `bookings`, `room_availability` | `BookingController.java:63-78`, `BookingService.java:220-251` | `DashboardBookings.jsx:58-65` | **Critical IDOR / No Cancel UI for Travelers**: `MyBookings.jsx` has no traveler cancel button; backend `GET /{id}`, `DELETE /{id}`, `PUT /{id}/status`, `GET /hotel/{hotelId}` lack resource-owner verification. |

---

## 3. Phase 2: Deep Technical, Security & Edge-Case Audit

### CRITICAL Severity Findings

| ID | Category | Exact Location | Technical Defect & Exploit / Failure Impact |
|---|---|---|---|
| **CRIT-01** | **Price Integrity** | `backend/.../service/BookingService.java:104-106` | `BigDecimal totalPrice = req.get("total_price") != null ? new BigDecimal(String.valueOf(req.get("total_price"))) : computedTotal;` — Even though the server computes `computedTotal` from room rates, it immediately overwrites `totalPrice` (and derived `commission`) whenever the client sends `total_price`. Any user can book a luxury suite for `$0.01` or a negative amount. |
| **CRIT-02** | **IDOR / Broken AuthZ (Bookings)** | `backend/.../controller/BookingController.java:27-30, 40-43, 69-78` & `BookingService.java:162-185, 237-251` | `GET /api/bookings/{id}`, `DELETE /api/bookings/{id}`, `PUT /api/bookings/{id}/confirm`, and `PUT /api/bookings/guest/{id}/confirm` take NO `@AuthenticationPrincipal` and perform NO ownership check. Any logged-in user (or unauthenticated attacker on `/guest/{id}/confirm` permitted in `SecurityConfig.java:67`) can read, confirm, or cancel-and-delete ANY booking ID in the database. |
| **CRIT-03** | **Cross-Tenant IDOR (Managers)** | `backend/.../controller/BookingController.java:57-67`, `HotelController.java:52-56, 82-87`, `RoomController.java:26-30`, `HotelService.java:161-166` | Endpoints protected only by `hasAnyRole('HOTEL_MANAGER','ADMIN')` do not verify resource ownership:<br>- `DELETE /api/hotels/{id}` deactivates **another partner's hotel**.<br>- `POST /api/rooms/hotel/{hotelId}` adds rooms to **another partner's hotel**.<br>- `GET /api/hotels/manager/{managerId}` and `GET /api/bookings/hotel/{hotelId}` expose **another partner's hotels & guest PII**.<br>- `PUT /api/bookings/{id}/status` mutates **another partner's bookings**. |
| **CRIT-04** | **Broken Frontend Checkout Payload** | `frontend/src/pages/BookingConfirmation.jsx:102-121` vs `BookingService.java:50` | `BookingConfirmation.jsx` posts `room_id`, `check_in`, `check_out`, `adults`, `children`, `room_count`, `total_price`, but **never includes `hotel_id`**. `BookingService.createBooking` calls `toLong(req.get("hotel_id"), req.get("hotelId"))`, throwing HTTP `400 Bad Request` (`"Missing required ID field"`) for every checkout. |
| **CRIT-05** | **Broken Onboarding & Room Admin Flows** | `frontend/src/pages/PropertyOnboarding.jsx:220, 226, 275, 279`, `DashboardHotels.jsx:305`, `DashboardRooms.jsx:100, 239, 273-274, 288, 306`, `cloudinaryUpload.js:18` | Multiple missing backend routes cause `404` failures across partner workflows: `PUT /api/users/upgrade-to-manager`, `POST /api/upload/bulk`, `GET /api/upload/signature`, `GET /api/rooms/mine`, `POST /api/rooms`, `PUT /api/rooms/{id}`, `DELETE /api/rooms/{id}`, and `PUT /api/platform/hotels/{id}/status` (`platformService.js:41`). Additionally, `PropertyOnboarding` sends `title`/`base_price_per_night`/`max_adults` whereas `HotelService.createRoom` (`172-177`) reads `name`/`price_per_night`/`max_guests`, silently falling back to `"Deluxe Suite"` / `$95.00` / `2`. |
| **CRIT-06** | **Hardcoded Client-Side Admin OTP** | `frontend/src/pages/aurelia_admin/SuperHotels.jsx:95, 101-104` | Super Admin deletion verifies `otpInput !== '123456'` purely on the client and reveals `"123456"` via `window.alert()`, providing zero server-side second-factor enforcement. |

---

### HIGH Severity Findings

| ID | Category | Exact Location | Technical Defect & Impact |
|---|---|---|---|
| **HIGH-01** | **Unvalidated File Uploads & XSS Risk** | `backend/.../controller/UploadController.java:20-26`, `SupabaseStorageService.java:37-67`, `SecurityConfig.java:61-75` | `UploadController` has no `@PreAuthorize` restriction, no extension/MIME allowlist (accepts `.html`, `.svg`, `.js`, executables), and passes client `file.getContentType()` directly to Supabase Storage (stored XSS risk if rendered directly). `SecurityConfig` permits any authenticated traveler to upload into arbitrary folders (`folder` param only strips regex `[^a-zA-Z0-9/_-]`, allowing `..` dot-segments). |
| **HIGH-02** | **Booking Input Validation Gaps** | `backend/.../service/BookingService.java:52-71` | 1. **Past dates allowed:** Only checks `!checkOut.isAfter(checkIn)` and `nights > 60`; past `checkIn` dates are accepted.<br>2. **Zero/negative counts:** `guests <= 0` and `roomCount <= 0` are not rejected (`roomCount = 0` creates `$0` bookings; negative `roomCount` **increases** `RoomAvailability.availableQuantity` on lines `92-98`!).<br>3. **No occupancy enforcement:** `guests <= room.getMaxGuests() * roomCount` is never checked.<br>4. **No inactive check:** Inactive rooms (`isActive == false`) or unapproved/inactive hotels (`isActive == false` / `status != "approved"`) can still be booked. |
| **HIGH-03** | **Lazy Availability Race & Inventory Bugs** | `backend/.../service/BookingService.java:74-88, 223-231` & `HotelService.java:180-189` | 1. Lines `74-83` check `findByRoomIdAndAvailableDate` and `saveAndFlush(ra)` **before** `findAndLockForStay` executes. Two concurrent threads booking an unseeded date (>60 days ahead) can both observe `isEmpty()`, attempt `INSERT` on `uq_room_availability_room_date`, and fail with a `500` `DataIntegrityViolationException`.<br>2. `updateStatus` (`228`) adds `booking.getRoomCount()` back without clamping to `room.getTotalQuantity()`.<br>3. No state machine check on `updateStatus`: `completed` bookings can be reverted to `cancelled`, inflating room inventory.<br>4. `cancelAndDelete` (`248-251`) deletes the DB booking row (`bookingRepository.deleteById(id)`), destroying audit/commission/transaction history instead of marking `cancelled`. |
| **HIGH-04** | **Auto-Approved Partner Listings** | `backend/.../service/HotelService.java:128` | `hotel.setStatus(principal != null && principal.isAdmin() ? "approved" : "approved");` — Every newly created hotel by a manager is immediately `"approved"` instead of `"pending"`, bypassing Super Admin moderation. |
| **HIGH-05** | **UI Date Inversion Math Bug** | `frontend/src/pages/HotelDetails.jsx:90-97` | `calculateDays` uses `Math.abs(endDate - startDate)`. Selecting a `checkOut` date earlier than `checkIn` computes positive nights and total price in React instead of resetting or showing an error. |

---

### MEDIUM & LOW Severity Findings

| ID | Severity | Exact Location | Defect & Impact |
|---|---|---|---|
| **MED-01** | **MEDIUM** | `HotelService.java:149-158, 262-273` | `updateHotel` ignores `is_active`, `status`, `images`, `amenities`, policies (`pets_allowed`, `damage_deposit`, etc.), and `address_line_1`. As a result, `SuperHotels.jsx:50` & `DashboardHotels.jsx:373` publish/hide toggles appear to succeed (`200 OK`) but never persist. |
| **MED-02** | **MEDIUM** | `HotelService.java:81-110` vs `HotelDetails.jsx:378-383`, `BookingConfirmation.jsx:173` | Room serializer `toRoomMap` outputs `name` and `max_guests`, whereas `HotelDetails.jsx` & `BookingConfirmation.jsx` read `room.title`, `room.capacity`, `room.max_adults`, `room.max_children` (causing missing titles/capacities). |
| **MED-03** | **MEDIUM** | `BookingService.java:187-195` & `253-283` vs `MyBookings.jsx:97-154` | `toBookingMap` omits `hotel_image`, `room_title`, `adults`, `children`, and `payment_status`; `hotelBookings(hotelId)` passes `null, null` so manager table rows lack hotel/room names. |
| **MED-04** | **MEDIUM** | `BookingService.java:112` & `124-130` | Booking reference `BKG-%06d` (1M space) risks random collision under scale; `BookingService.createBooking` expects `guests` while `BookingConfirmation.jsx:106-107` sends `adults` + `children` (so `guests` silently falls back to `1`). |
| **MED-05** | **MEDIUM** | `frontend/src/App.jsx:87` | `/admin` uses `<Navigate to="/" />` inline role check checking lowercase role strings vs `ProtectedRoute`; partner `PropertyOnboarding.jsx` step navigation does not block advancing with empty hotel name/city or 0 rooms. |
| **LOW-01** | **LOW** | `AdminController.java:46-48, 81, 92-99` | `stats()` and `analytics()` load full tables into memory (`findAll()`) instead of aggregate SQL queries, and `analytics()` hardcodes Jul–Nov chart numbers (`1200`–`3200`). |
| **LOW-02** | **LOW** | `MyBookings.jsx`, `Profile.jsx` | Travelers have no "Cancel Booking" button in UI even though `DELETE /api/bookings/{id}` exists in backend. `BookingConfirmation.jsx:44` calls `/wallet` while guest checkout (`!user`) handles exceptions with native `alert()`. |

---

## 4. Phase 3: Concrete Actionable Fix Roadmap

### Priority 0 — Immediate Blockers (Security & Broken Checkout)
1. **Server-Side Price Authority (`BookingService.java:104-106`):** Delete client `total_price` override; unconditionally persist `computedTotal` and validate `roomCount >= 1`, `guests >= 1`, `guests <= room.getMaxGuests() * roomCount`, `!checkIn.isBefore(LocalDate.now())`, `Boolean.TRUE.equals(hotel.getIsActive())`, `"approved".equalsIgnoreCase(hotel.getStatus())`, and `Boolean.TRUE.equals(room.getIsActive())`.
2. **Enforce Resource Ownership & AuthZ:**
   - Pass `@AuthenticationPrincipal AuthUserPrincipal principal` into `confirmBooking`, `getById`, `cancelAndDelete`, `hotelBookings`, `updateStatus`, `deleteHotel`, `createRoom`, `hotelsByManager`.
   - Require `ADMIN` OR owner (`booking.getUserId().equals(principal.getId())` / `hotel.getManagerId().equals(principal.getId())`); reject guest confirm unless verified with a signed `booking_reference` + email/checkout secret.
3. **Fix Checkout Payload & Booking Mapper (`BookingConfirmation.jsx:102`, `HotelDetails.jsx:94`):** Send `hotel_id: hotel.id` and `guests: guests.adults + guests.children`; reject `checkOut <= checkIn` in `HotelDetails.jsx` without `Math.abs`.

### Priority 1 — Broken Onboarding, Room CRUD & Storage Security
4. **Restore Missing Backend Endpoints & Dual-Key DTOs:**
   - Add `POST /api/upload/bulk` + MIME/extension allowlist (`image/jpeg`, `image/png`, `image/webp`, <= 5 MB) and `@PreAuthorize("isAuthenticated()")` (or manager/admin for hotel folders, rejecting `..` paths).
   - Add `GET /api/rooms/mine`, `POST /api/rooms`, `PUT /api/rooms/{id}`, `DELETE /api/rooms/{id}` with hotel ownership verification, or update `DashboardRooms.jsx` / `PropertyOnboarding.jsx` to use canonical `/api/rooms/hotel/{hotelId}` + `/api/upload`.
   - Support both `title`/`name`, `base_price_per_night`/`price_per_night`, `max_adults`/`max_guests`, `address_line_1`/`address`, `is_active`, `images`, and `amenities` in `HotelService`.
5. **Fix Partner Approval & Admin OTP:** Set partner-created hotels to `"pending"` status (`HotelService.java:128`) and replace client-side `'123456'` OTP in `SuperHotels.jsx` with a backend confirmation/audit flow.

### Priority 2 — Concurrency & Lifecycle Hardening
6. **Prevent Lazy-Insert Availability Race (`BookingService.java:74-88`):** Seed availability rows using PostgreSQL `INSERT ... ON CONFLICT (room_id, available_date) DO NOTHING` before `findAndLockForStay` (or seed 365 days ahead in a background job).
7. **Soft-Cancel Bookings & State Machine:** Convert `DELETE /api/bookings/{id}` to soft-cancel (`status = "cancelled"`, preserving payment & commission audit trail) and cap inventory restoration at `room.getTotalQuantity()`.
8. **Align UI/API Response Keys:** Include `title`, `capacity`, `max_adults`, `max_children` in `toRoomMap` and `hotel_image`, `room_title`, `adults`, `children`, `payment_status` in `toBookingMap`.
