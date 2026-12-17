"""Dijkstra shortest-path route optimizer for Sri Lankan visiting stops and hotel anchors."""

from __future__ import annotations

import heapq
import math
from typing import Any, Dict, List, Optional, Tuple


HILL_COUNTRY_CITIES = {
    "kandy", "ella", "nuwara eliya", "badulla", "matale",
    "haputale", "bandarawela", "hatton", "hanthana", "peradeniya",
}


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = 6371.0
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp = math.radians(lat2 - lat1)
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return r * 2.0 * math.atan2(math.sqrt(a), math.sqrt(1.0 - a))


def _is_hill_country(node: Dict[str, Any]) -> bool:
    city = str(node.get("city", "") or node.get("district", "") or "").strip().lower()
    if any(hc in city for hc in HILL_COUNTRY_CITIES):
        return True
    lat = float(node.get("latitude", node.get("lat", 0.0)) or 0.0)
    lng = float(node.get("longitude", node.get("lng", 0.0)) or 0.0)
    return 6.65 <= lat <= 7.45 and 80.45 <= lng <= 81.15


def terrain_factor(node_a: Dict[str, Any], node_b: Dict[str, Any]) -> float:
    """Returns 1.65x tortuosity for Sri Lanka hill country, 1.30x for coastal/flat routes."""
    if _is_hill_country(node_a) or _is_hill_country(node_b):
        return 1.65
    return 1.30


def estimate_road_distance_km(
    node_a: Dict[str, Any],
    node_b: Dict[str, Any],
    cached_distances: Optional[Dict[Tuple[str, str], float]] = None,
) -> float:
    id_a = str(node_a.get("node_id", node_a.get("id", "")))
    id_b = str(node_b.get("node_id", node_b.get("id", "")))
    if cached_distances:
        if (id_a, id_b) in cached_distances:
            return float(cached_distances[(id_a, id_b)])
        if (id_b, id_a) in cached_distances:
            return float(cached_distances[(id_b, id_a)])

    lat1 = float(node_a.get("latitude", node_a.get("lat", 7.8731)))
    lng1 = float(node_a.get("longitude", node_a.get("lng", 80.7718)))
    lat2 = float(node_b.get("latitude", node_b.get("lat", 7.8731)))
    lng2 = float(node_b.get("longitude", node_b.get("lng", 80.7718)))

    straight = haversine_km(lat1, lng1, lat2, lng2)
    return round(straight * terrain_factor(node_a, node_b), 2)


def estimate_drive_minutes(distance_km: float, node_a: Dict[str, Any], node_b: Dict[str, Any]) -> int:
    if distance_km <= 0.05:
        return 0
    avg_speed_kmh = 34.0 if (_is_hill_country(node_a) or _is_hill_country(node_b)) else 50.0
    mins = (distance_km / avg_speed_kmh) * 60.0 + 4.0
    return max(3, int(round(mins)))


def build_weighted_road_graph(
    nodes: List[Dict[str, Any]],
    cached_distances: Optional[Dict[Tuple[str, str], float]] = None,
    k_neighbors: int = 4,
) -> Dict[str, List[Tuple[str, float]]]:
    """Constructs a connected weighted undirected graph over visiting/anchor nodes."""
    graph: Dict[str, List[Tuple[str, float]]] = {str(n["node_id"]): [] for n in nodes}
    n_count = len(nodes)
    if n_count <= 1:
        return graph

    added_edges: set[Tuple[str, str]] = set()

    def _add_edge(u_id: str, v_id: str, weight: float) -> None:
        if u_id == v_id:
            return
        pair = (min(u_id, v_id), max(u_id, v_id))
        if pair in added_edges:
            return
        added_edges.add(pair)
        graph[u_id].append((v_id, weight))
        graph[v_id].append((u_id, weight))

    # Connect each node to its k nearest road-weighted neighbors
    for i, node_a in enumerate(nodes):
        dists: List[Tuple[float, int]] = []
        for j, node_b in enumerate(nodes):
            if i == j:
                continue
            w = estimate_road_distance_km(node_a, node_b, cached_distances)
            dists.append((w, j))
        dists.sort(key=lambda item: item[0])
        for w, j in dists[: max(2, min(k_neighbors, len(dists)))]:
            _add_edge(str(node_a["node_id"]), str(nodes[j]["node_id"]), w)

    # Ensure full graph connectivity across clusters via minimum bridge edges
    visited = set()
    stack = [str(nodes[0]["node_id"])]
    while stack:
        cur = stack.pop()
        if cur in visited:
            continue
        visited.add(cur)
        for nxt, _ in graph[cur]:
            if nxt not in visited:
                stack.append(nxt)

    node_by_id = {str(n["node_id"]): n for n in nodes}
    while len(visited) < n_count:
        best_pair: Optional[Tuple[str, str, float]] = None
        for u_id in visited:
            for v_id in graph:
                if v_id in visited:
                    continue
                w = estimate_road_distance_km(node_by_id[u_id], node_by_id[v_id], cached_distances)
                if best_pair is None or w < best_pair[2]:
                    best_pair = (u_id, v_id, w)
        if best_pair is None:
            break
        _add_edge(best_pair[0], best_pair[1], best_pair[2])
        # Flood fill new component
        comp_stack = [best_pair[1]]
        while comp_stack:
            c = comp_stack.pop()
            if c in visited:
                continue
            visited.add(c)
            for nxt, _ in graph[c]:
                if nxt not in visited:
                    comp_stack.append(nxt)

    return graph


def dijkstra_shortest_paths(
    graph: Dict[str, List[Tuple[str, float]]],
    source_id: str,
) -> Tuple[Dict[str, float], Dict[str, Optional[str]]]:
    """Standard min-heap Dijkstra algorithm returning shortest distances and predecessor map."""
    distances: Dict[str, float] = {node_id: float("inf") for node_id in graph}
    previous: Dict[str, Optional[str]] = {node_id: None for node_id in graph}
    if source_id not in graph:
        return distances, previous

    distances[source_id] = 0.0
    pq: List[Tuple[float, str]] = [(0.0, source_id)]

    while pq:
        cur_dist, u = heapq.heappop(pq)
        if cur_dist > distances[u]:
            continue
        for v, weight in graph.get(u, []):
            alt = cur_dist + weight
            if alt < distances[v]:
                distances[v] = alt
                previous[v] = u
                heapq.heappush(pq, (alt, v))

    return distances, previous


def reconstruct_path(previous: Dict[str, Optional[str]], target_id: str) -> List[str]:
    path: List[str] = []
    cur: Optional[str] = target_id
    guard = 0
    while cur is not None and guard < 1000:
        path.append(cur)
        cur = previous.get(cur)
        guard += 1
    path.reverse()
    return path


def optimize_route_with_dijkstra(
    stops: List[Dict[str, Any]],
    origin_node: Dict[str, Any],
    cached_distances: Optional[Dict[Tuple[str, str], float]] = None,
) -> Dict[str, Any]:
    """
    Orders stops to minimize road travel using repeated Dijkstra shortest-path queries
    over a weighted Sri Lankan road graph.
    Returns ordered stops enriched with:
      order_index, distance_from_prev_km, estimated_drive_minutes, shortest_path_nodes
    plus total_route_distance_km and total_drive_minutes.
    """
    if not stops:
        return {
            "ordered_stops": [],
            "total_route_distance_km": 0.0,
            "total_drive_minutes": 0,
        }

    # Build tagged nodes
    origin = dict(origin_node)
    origin_id = "__origin__"
    origin["node_id"] = origin_id
    origin.setdefault("name", origin.get("city", "Origin"))

    tagged_stops: List[Dict[str, Any]] = []
    for idx, s in enumerate(stops):
        copy_s = dict(s)
        copy_s["node_id"] = f"stop_{idx}"
        tagged_stops.append(copy_s)

    all_nodes = [origin] + tagged_stops
    graph = build_weighted_road_graph(all_nodes, cached_distances=cached_distances, k_neighbors=5)
    node_by_id = {n["node_id"]: n for n in all_nodes}

    remaining_ids = [n["node_id"] for n in tagged_stops]
    current_id = origin_id
    ordered: List[Dict[str, Any]] = []
    total_km = 0.0
    total_mins = 0

    while remaining_ids:
        dists, prev = dijkstra_shortest_paths(graph, current_id)
        # Prefer visiting non-hotel stops during sightseeing leg if mixed, or pure nearest shortest path
        best_next_id = min(remaining_ids, key=lambda nid: dists.get(nid, float("inf")))
        leg_km = dists.get(best_next_id, float("inf"))
        if not math.isfinite(leg_km):
            leg_km = estimate_road_distance_km(node_by_id[current_id], node_by_id[best_next_id], cached_distances)
            path_ids = [current_id, best_next_id]
        else:
            path_ids = reconstruct_path(prev, best_next_id)

        leg_km = round(float(leg_km), 2)
        leg_mins = estimate_drive_minutes(leg_km, node_by_id[current_id], node_by_id[best_next_id])
        path_names = [str(node_by_id[pid].get("name") or node_by_id[pid].get("title") or pid) for pid in path_ids]

        chosen = dict(node_by_id[best_next_id])
        chosen.pop("node_id", None)
        chosen["order_index"] = len(ordered) + 1
        chosen["distance_from_prev_km"] = leg_km
        chosen["estimated_drive_minutes"] = leg_mins
        chosen["shortest_path_nodes"] = path_names

        ordered.append(chosen)
        total_km += leg_km
        total_mins += leg_mins
        remaining_ids.remove(best_next_id)
        current_id = best_next_id

    return {
        "ordered_stops": ordered,
        "total_route_distance_km": round(total_km, 2),
        "total_drive_minutes": total_mins,
    }
