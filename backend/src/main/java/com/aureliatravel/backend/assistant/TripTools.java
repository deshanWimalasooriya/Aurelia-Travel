package com.aureliatravel.backend.assistant;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.SmartPlanService;
import com.aureliatravel.backend.service.TripProposalService;
import com.aureliatravel.backend.service.TripProposalService.TripEdit;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.*;

/**
 * The tools the model may use while answering one message. They search, and collect edits for a
 * proposal. None of them saves, books or pays, and the trip and the user are fixed by the server.
 */
class TripTools {

    private static final int MAX_SUGGESTIONS = 12;
    private static final Map<String, Object> INT = Map.of("type", "integer");
    private static final Map<String, Object> HOTEL_DAY = Map.of("type", "integer",
            "description", "The day to change. Leave it out to change the whole trip");
    private static final Map<String, Object> NUMBER = Map.of("type", "number");
    private static final Map<String, Object> TEXT = Map.of("type", "string");

    static final List<Map<String, Object>> DEFINITIONS = List.of(
            define("find_places", "Find places to visit that are not in the trip yet. Returns placeId, name, city and cost.",
                    Map.of("city", TEXT, "maxCostUSD", NUMBER), List.of()),
            define("find_hotels", "Find hotels. Returns hotelId, name, city and price per night.",
                    Map.of("city", TEXT, "maxPricePerNightUSD", NUMBER), List.of()),
            define("remove_stop", "Remove a place from the trip.", Map.of("stopId", INT), List.of("stopId")),
            define("move_stop", "Move a place to another day.", Map.of("stopId", INT, "toDay", INT), List.of("stopId", "toDay")),
            define("swap_stop", "Replace a place with one from find_places.",
                    Map.of("stopId", INT, "placeId", INT), List.of("stopId", "placeId")),
            define("add_stop", "Add a place from find_places to a day.",
                    Map.of("day", INT, "placeId", INT), List.of("day", "placeId")),
            define("change_hotel", "Change to a hotel from find_hotels, for one day or the whole trip.",
                    Map.of("day", HOTEL_DAY, "hotelId", INT), List.of("hotelId")),
            define("add_days", "Add days at the end of the trip. Places and a hotel are chosen automatically.",
                    Map.of("count", INT), List.of("count")));

    private final TripProposalService proposals;
    private final SmartPlanService planner;
    private final Long tripId;
    private final AuthUserPrincipal user;
    private final String destination;
    private final Map<Integer, Long> hotelOfDay = new LinkedHashMap<>();
    private final Set<Integer> hotelStops = new HashSet<>();
    private final Set<Long> tripPlaces = new LinkedHashSet<>();
    private final Set<Long> knownPlaces = new HashSet<>();
    private final Set<Long> knownHotels = new HashSet<>();
    private final Map<String, Map<String, Object>> found = new LinkedHashMap<>();
    private final List<TripEdit> edits = new ArrayList<>();

    TripTools(TripProposalService proposals, SmartPlanService planner, Map<String, Object> trip,
              Long tripId, AuthUserPrincipal user) {
        this.proposals = proposals;
        this.planner = planner;
        this.tripId = tripId;
        this.user = user;
        this.destination = String.valueOf(trip.get("destination"));
        for (Object day : (List<?>) trip.get("days")) {
            for (Object o : (List<?>) ((Map<?, ?>) day).get("stops")) {
                Map<?, ?> stop = (Map<?, ?>) o;
                if ("hotel".equals(stop.get("type"))) {
                    hotelStops.add((Integer) stop.get("stopId"));
                    hotelOfDay.put((Integer) ((Map<?, ?>) day).get("day"), (Long) stop.get("referenceId"));
                }
                if (stop.get("referenceId") instanceof Long ref) {
                    ("hotel".equals(stop.get("type")) ? knownHotels : tripPlaces).add(ref);
                }
            }
        }
    }

    private static class UnknownIdException extends RuntimeException {
        private final String type;

        UnknownIdException(String field, String type) {
            super("Unknown " + field + ". Choose one of these and call the tool again");
            this.type = type;
        }
    }

    /** What was found for this message, short enough to keep with the reply. */
    List<Map<String, Object>> suggestions() {
        return found.values().stream().limit(MAX_SUGGESTIONS).toList();
    }

    /** Lets the model use ids found for an earlier reply. They are still checked like any other edit. */
    void remember(List<?> suggestions) {
        for (Object o : suggestions) {
            if (!(o instanceof Map<?, ?> item)) continue;
            if (item.get("hotelId") instanceof Number id) knownHotels.add(id.longValue());
            if (item.get("placeId") instanceof Number id) knownPlaces.add(id.longValue());
        }
    }

    List<TripEdit> edits() {
        return List.copyOf(edits);
    }

    /** Always answers, with {"error": ...} when the call made no sense, so the model can correct itself. */
    Map<String, Object> run(AssistantModel.ToolCall call) {
        Map<String, Object> args = call.arguments();
        if (args == null) return error("The arguments were not valid JSON");
        try {
            return switch (call.name()) {
                case "find_places" -> search("place", args, "maxCostUSD");
                case "find_hotels" -> search("hotel", args, "maxPricePerNightUSD");
                case "remove_stop" -> edit(new TripEdit("REMOVE_STOP", placeStop(args), null, null, null, null));
                case "move_stop" -> edit(new TripEdit("MOVE_STOP", placeStop(args), intOf(args, "toDay"), null, null, null));
                case "swap_stop" -> edit(new TripEdit("SWAP_STOP", placeStop(args), null, knownPlace(args), null, null));
                case "add_stop" -> edit(new TripEdit("ADD_STOP", null, intOf(args, "day"), knownPlace(args), null, null));
                case "change_hotel" -> changeHotel(args);
                case "add_days" -> edit(new TripEdit("ADD_DAYS", null, null, null, null, intOf(args, "count")));
                default -> error("There is no tool with that name");
            };
        } catch (UnknownIdException ex) {
            // Small models often guess an id first and then give up, so the real choices come with the error.
            return Map.of("error", ex.getMessage(), "choices", search(ex.type, Map.of(), null).get("results"));
        } catch (IllegalArgumentException ex) {
            return error(ex.getMessage());
        } catch (ResponseStatusException ex) {
            return error(ex.getReason());
        }
    }

    private Map<String, Object> search(String type, Map<String, Object> args, String limitName) {
        Object rawCity = args.get("city");
        String city = rawCity == null || String.valueOf(rawCity).isBlank() ? destination : String.valueOf(rawCity).trim();
        if (city.length() > 80) throw new IllegalArgumentException("Unknown city");
        boolean hotel = "hotel".equals(type);
        List<Long> exclude = hotel ? List.of() : List.copyOf(tripPlaces);
        BigDecimal limit = limitName != null ? decimalOf(args, limitName) : null;
        List<?> items = (List<?>) planner.getAlternatives(city, type, exclude, limit).get("data");
        boolean nothingThatCheap = limit != null && items.stream().allMatch(TripTools::inOtherCity);
        if (nothingThatCheap) items = (List<?>) planner.getAlternatives(city, type, exclude, null).get("data");
        // Suggestions from other cities only when the city has nothing: for a hotel they mean a long drive.
        if (hotel && !items.stream().allMatch(TripTools::inOtherCity)) {
            items = items.stream().filter(o -> !inOtherCity(o)).toList();
        }

        List<Map<String, Object>> results = new ArrayList<>();
        for (Object o : items) {
            Map<?, ?> item = (Map<?, ?>) o;
            Long id = (Long) item.get("id");
            (hotel ? knownHotels : knownPlaces).add(id);
            // No descriptions: hotels write those themselves, and the model doesn't need them.
            Map<String, Object> out = new LinkedHashMap<>();
            out.put(hotel ? "hotelId" : "placeId", id);
            out.put("name", item.get("name"));
            out.put("city", item.get("city"));
            if (inOtherCity(item)) out.put("inAnotherCity", true);
            if (hotel) {
                out.put("pricePerNightUSD", item.get("costUSD"));
                out.put("level", item.get("tier"));
                out.put("amenities", item.get("amenities"));
            } else {
                out.put("category", item.get("category"));
                out.put("costUSD", item.get("costUSD"));
                out.put("minutes", item.get("durationMins"));
            }
            results.add(out);
            Map<String, Object> brief = new LinkedHashMap<>(out);
            brief.keySet().removeAll(List.of("level", "amenities", "category", "minutes"));
            found.put(type + id, brief);
        }
        if (results.isEmpty()) return Map.of("results", results, "note", "Nothing found");
        return nothingThatCheap
                ? Map.of("results", results, "note", "Nothing at or below that price. These cost more than the limit")
                : Map.of("results", results);
    }

    private static boolean inOtherCity(Object item) {
        return Boolean.TRUE.equals(((Map<?, ?>) item).get("otherCity"));
    }

    private Map<String, Object> changeHotel(Map<String, Object> args) {
        Long hotelId = knownHotel(args);
        if (args.get("day") != null) {
            return edit(new TripEdit("CHANGE_HOTEL", null, intOf(args, "day"), null, hotelId, null));
        }
        return edit(hotelOfDay.entrySet().stream().filter(day -> !hotelId.equals(day.getValue()))
                .map(day -> new TripEdit("CHANGE_HOTEL", null, day.getKey(), null, hotelId, null))
                .toArray(TripEdit[]::new));
    }

    private Map<String, Object> edit(TripEdit... wanted) {
        List<TripEdit> next = new ArrayList<>(edits);
        for (TripEdit edit : wanted) {
            if (!next.contains(edit)) next.add(edit);
        }
        if (wanted.length == 0) return error("The trip already has that");
        if (next.size() > edits.size()) {
            proposals.check(tripId, next, user);
            edits.clear();
            edits.addAll(next);
        }
        return Map.of("ok", true, "note", "Prepared, not applied yet. You can review it and press Apply, or ask for something else.");
    }

    private Integer placeStop(Map<String, Object> args) {
        int stopId = intOf(args, "stopId");
        if (hotelStops.contains(stopId)) throw new IllegalArgumentException("That is a hotel. Use change_hotel with the day");
        return stopId;
    }

    private Long knownPlace(Map<String, Object> args) {
        Long id = (long) intOf(args, "placeId");
        if (!knownPlaces.contains(id)) throw new UnknownIdException("placeId", "place");
        return id;
    }

    private Long knownHotel(Map<String, Object> args) {
        Long id = (long) intOf(args, "hotelId");
        if (!knownHotels.contains(id)) throw new UnknownIdException("hotelId", "hotel");
        return id;
    }

    /** Small models often send numbers as text ("2") or with a decimal point (2.0). */
    private static int intOf(Map<String, Object> args, String name) {
        BigDecimal value = decimalOf(args, name);
        if (value == null) throw new IllegalArgumentException(name + " is missing");
        try {
            return value.intValueExact();
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException(name + " must be a whole number");
        }
    }

    private static BigDecimal decimalOf(Map<String, Object> args, String name) {
        Object value = args.get(name);
        if (value == null || String.valueOf(value).isBlank()) return null;
        String text = String.valueOf(value).trim();
        if (!text.matches("-?\\d{1,9}(\\.\\d{1,6})?")) throw new IllegalArgumentException(name + " must be a number");
        return new BigDecimal(text);
    }

    private static Map<String, Object> error(String message) {
        return Map.of("error", message != null ? message : "That did not work");
    }

    private static Map<String, Object> define(String name, String description, Map<String, Object> properties, List<String> required) {
        return Map.of("type", "function", "function", Map.of(
                "name", name,
                "description", description,
                "parameters", Map.of("type", "object", "properties", new TreeMap<>(properties), "required", required)));
    }
}
