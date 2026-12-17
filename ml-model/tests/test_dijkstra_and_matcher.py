"""Unit tests verifying Dijkstra shortest-path ordering and NLP description hotel matching."""

import unittest

from app.db import FALLBACK_HOTELS
from app.services.dijkstra_router import (
    build_weighted_road_graph,
    dijkstra_shortest_paths,
    optimize_route_with_dijkstra,
)
from app.services.hotel_matcher import rank_hotels_personalized


class TestDijkstraAndHotelMatcher(unittest.TestCase):
    def test_dijkstra_orders_by_minimum_road_travel(self):
        origin = {"name": "Colombo", "city": "Colombo", "latitude": 6.9271, "longitude": 79.8612}
        # intentionally out-of-order stops (far -> near -> mid)
        stops = [
            {"id": 3, "name": "Ella Nine Arches", "city": "Ella", "latitude": 6.8768, "longitude": 81.0608},
            {"id": 1, "name": "Negombo Lagoon", "city": "Colombo", "latitude": 7.1856, "longitude": 79.8414},
            {"id": 2, "name": "Kandy Tooth Temple", "city": "Kandy", "latitude": 7.2936, "longitude": 80.6413},
        ]

        res = optimize_route_with_dijkstra(stops, origin)
        ordered = res["ordered_stops"]
        self.assertEqual(len(ordered), 3)
        self.assertEqual(ordered[0]["name"], "Negombo Lagoon")
        self.assertEqual(ordered[1]["name"], "Kandy Tooth Temple")
        self.assertEqual(ordered[2]["name"], "Ella Nine Arches")
        self.assertGreater(res["total_route_distance_km"], 0)
        for idx, s in enumerate(ordered, start=1):
            self.assertEqual(s["order_index"], idx)
            self.assertGreater(s["distance_from_prev_km"], 0)
            self.assertGreater(s["estimated_drive_minutes"], 0)
            self.assertTrue(len(s["shortest_path_nodes"]) >= 2)

        # Also test direct graph shortest path calculation
        graph = build_weighted_road_graph([{"node_id": "a", "latitude": 6.9, "longitude": 79.8},
                                           {"node_id": "b", "latitude": 7.2, "longitude": 80.6},
                                           {"node_id": "c", "latitude": 6.8, "longitude": 81.0}])
        dists, _ = dijkstra_shortest_paths(graph, "a")
        self.assertEqual(dists["a"], 0.0)
        self.assertGreater(dists["b"], 0.0)
        self.assertGreater(dists["c"], dists["b"])

    def test_nlp_hotel_matcher_and_luxury_personalization(self):
        ranked = rank_hotels_personalized(
            hotels=FALLBACK_HOTELS,
            destination_city="Ella",
            route_centroid=(6.87, 81.05),
            daily_lodging_budget=200.0,
            accommodation_description="quiet boutique villa with infinity pool and tea plantation view",
            user_vibes=["Chill", "Nature"],
            user_profile={"luxury_affinity_score": 0.9, "preferred_amenities": {"infinity_pool": 0.9}},
        )
        self.assertTrue(len(ranked) >= 2)
        self.assertEqual(ranked[0]["name"], "Nine Skies Mountain Villa")
        self.assertGreater(ranked[0]["description_match_score"], ranked[1]["description_match_score"])
        self.assertIn("match_reason", ranked[0])


if __name__ == "__main__":
    unittest.main()
