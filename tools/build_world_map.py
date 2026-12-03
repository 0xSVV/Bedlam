#!/usr/bin/env python3
"""Offline generator for Bedlam's bundled world vector map (`world_map.bin`).

Data sources (both Public Domain / CC0):
    1. Natural Earth 1:50m Admin 0 – Countries (v5.1.2)
       https://raw.githubusercontent.com/nvkelso/natural-earth-vector/v5.1.2/geojson/ne_50m_admin_0_countries.geojson
    2. Natural Earth 1:50m Populated Places Simple (v5.1.2)
       https://raw.githubusercontent.com/nvkelso/natural-earth-vector/v5.1.2/geojson/ne_50m_populated_places_simple.geojson

Topology-preserving simplification:
    All retained exterior rings are decomposed into undirected topological arcs between degree!=2
    junctions (tri-points and coastline/border intersections). Each unique canonical arc is
    simplified once in normalized Web Mercator space and quantized to UInt16 once, then stitched
    back into each polygon in its original winding direction. Adjacent countries therefore share
    bit-for-bit identical quantized vertices along every shared border with zero gaps or overlaps.

Binary format (Version 2, big-endian):
    Header (8 bytes):
        magic:   4 bytes = b"BMAP"
        version: uint16  = 2
        flags:   uint16  = 0 (reserved)
    Polygon table:
        polygonCount: uint16 (<= 16384)
        For each polygon (exterior ring, positive signed area in Web Mercator):
            vertexCount: uint16 (>= 3, <= 65535)
            vertices:    vertexCount * 4 bytes of (x: uint16, y: uint16)
                         representing normalized Web Mercator [0.0, 1.0] x [0.0, 1.0]
                         where x = uint16 / 65535.0 and y = uint16 / 65535.0.
    Label table (Version >= 2, pre-sorted in rendering priority order):
        labelCount: uint16 (<= 4096)
        For each label:
            x:       uint16 (normalized Web Mercator x / 65535.0)
            y:       uint16 (normalized Web Mercator y / 65535.0)
            kind:    uint8  (0 = country, 1 = capital city, 2 = major city)
            rank:    uint8  (0..255, lower = higher importance)
            nameLen: uint8  (UTF-8 byte length, 1..64)
            name:    nameLen bytes (UTF-8)

Usage:
    python tools/build_world_map.py \\
        --input path/to/ne_50m_admin_0_countries.geojson \\
        --cities path/to/ne_50m_populated_places_simple.geojson \\
        --output app/src/main/assets/world_map.bin
"""

from __future__ import annotations

import argparse
import io
import json
import math
import struct
import zipfile
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path
from typing import Iterable, Sequence

MAGIC = b"BMAP"
VERSION = 2
FLAGS = 0
MAX_POLYGONS = 16_384
MAX_LABELS = 4_096
MAX_LABEL_NAME_BYTES = 64
MAX_UINT16 = 65_535
MAX_MERCATOR_LAT = 85.05112877980659

LABEL_KIND_COUNTRY = 0
LABEL_KIND_CAPITAL = 1
LABEL_KIND_CITY = 2

LonLatKey = tuple[int, int]
Point = tuple[float, float]
QuantizedPoint = tuple[int, int]


@dataclass(frozen=True)
class MapLabelEntry:
    ux: int
    uy: int
    kind: int
    rank: int
    name: str
    sort_key: tuple[int, int, int, float]


def project_mercator(lon: float, lat: float) -> Point:
    """Project WGS84 (lon, lat) in degrees to normalized Web Mercator [0.0, 1.0]."""
    x = min(max((lon + 180.0) / 360.0, 0.0), 1.0)
    clamped_lat = min(max(lat, -MAX_MERCATOR_LAT), MAX_MERCATOR_LAT)
    lat_rad = math.radians(clamped_lat)
    y = (1.0 - math.log(math.tan(lat_rad) + 1.0 / math.cos(lat_rad)) / math.pi) / 2.0
    y = min(max(y, 0.0), 1.0)
    return (x, y)


def quantize_point(x: float, y: float) -> QuantizedPoint:
    ux = min(max(int(round(x * MAX_UINT16)), 0), MAX_UINT16)
    uy = min(max(int(round(y * MAX_UINT16)), 0), MAX_UINT16)
    return (ux, uy)


def polygon_signed_area(points: Sequence[Point]) -> float:
    """Compute signed area via the shoelace formula."""
    n = len(points)
    if n < 3:
        return 0.0
    area = 0.0
    for i in range(n):
        x1, y1 = points[i]
        x2, y2 = points[(i + 1) % n]
        area += x1 * y2 - x2 * y1
    return 0.5 * area


def _point_segment_dist_sq(p: Point, a: Point, b: Point) -> float:
    ax, ay = a
    bx, by = b
    px, py = p
    dx = bx - ax
    dy = by - ay
    if dx == 0.0 and dy == 0.0:
        return (px - ax) ** 2 + (py - ay) ** 2
    t = ((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy)
    if t < 0.0:
        t = 0.0
    elif t > 1.0:
        t = 1.0
    proj_x = ax + t * dx
    proj_y = ay + t * dy
    return (px - proj_x) ** 2 + (py - proj_y) ** 2


def _dp_open(points: Sequence[Point], eps_sq: float) -> list[Point]:
    """Iterative Douglas-Peucker on an open polyline."""
    n = len(points)
    if n <= 2:
        return list(points)

    keep = [False] * n
    keep[0] = True
    keep[-1] = True
    stack = [(0, n - 1)]

    while stack:
        start, end = stack.pop()
        if end - start <= 1:
            continue
        a = points[start]
        b = points[end]
        max_dist_sq = -1.0
        max_idx = -1
        for i in range(start + 1, end):
            d_sq = _point_segment_dist_sq(points[i], a, b)
            if d_sq > max_dist_sq:
                max_dist_sq = d_sq
                max_idx = i
        if max_dist_sq > eps_sq and max_idx != -1:
            keep[max_idx] = True
            stack.append((start, max_idx))
            stack.append((max_idx, end))

    return [pt for pt, k in zip(points, keep) if k]


def simplify_closed_ring(points: Sequence[Point], tolerance: float) -> list[Point]:
    """Simplify a closed ring (without repeated closing vertex) using Douglas-Peucker."""
    n = len(points)
    if n <= 3 or tolerance <= 0.0:
        return list(points)

    p0 = points[0]
    farthest_idx = 1
    farthest_dist_sq = -1.0
    for i in range(1, n):
        dx = points[i][0] - p0[0]
        dy = points[i][1] - p0[1]
        d_sq = dx * dx + dy * dy
        if d_sq > farthest_dist_sq:
            farthest_dist_sq = d_sq
            farthest_idx = i

    eps_sq = tolerance * tolerance
    first_half = _dp_open(points[: farthest_idx + 1], eps_sq)
    second_half = _dp_open(list(points[farthest_idx:]) + [p0], eps_sq)
    return first_half[:-1] + second_half[:-1]


def quantize_open_arc(points: Sequence[Point]) -> list[QuantizedPoint]:
    """Quantize an open arc to UInt16 pairs, preserving start and end endpoints."""
    result: list[QuantizedPoint] = []
    for x, y in points:
        q = quantize_point(x, y)
        if not result or result[-1] != q:
            result.append(q)
    return result


def dedupe_closed_ring(points: Sequence[QuantizedPoint]) -> list[QuantizedPoint]:
    result: list[QuantizedPoint] = []
    for q in points:
        if not result or result[-1] != q:
            result.append(q)
    while len(result) > 1 and result[-1] == result[0]:
        result.pop()
    return result


def iter_exterior_rings(geometry: dict) -> Iterable[list[list[float]]]:
    gtype = geometry.get("type")
    coords = geometry.get("coordinates") or []
    if gtype == "Polygon":
        if coords:
            yield coords[0]
    elif gtype == "MultiPolygon":
        for polygon in coords:
            if polygon:
                yield polygon[0]


def clean_label_name(raw: str | None) -> str | None:
    if not raw:
        return None
    cleaned = " ".join(raw.split())
    if not cleaned:
        return None
    encoded = cleaned.encode("utf-8")
    if len(encoded) > MAX_LABEL_NAME_BYTES:
        while len(cleaned.encode("utf-8")) > MAX_LABEL_NAME_BYTES:
            cleaned = cleaned[:-1]
        cleaned = cleaned.strip()
    return cleaned or None


def _lonlat_key(lon: float, lat: float) -> LonLatKey:
    # Micro-degree integer snapping (~11cm) preserves exact Natural Earth shared vertices
    # while eliminating IEEE-754 rounding noise.
    return (int(round(lon * 1_000_000)), int(round(lat * 1_000_000)))


def _canonical_closed_loop(keys: Sequence[LonLatKey]) -> tuple[tuple[LonLatKey, ...], bool]:
    """Rotate a closed loop to start at its minimum key and choose canonical orientation."""
    n = len(keys)
    min_idx = min(range(n), key=lambda i: keys[i])
    fwd = tuple(keys[(min_idx + k) % n] for k in range(n))
    rev = tuple(keys[(min_idx - k) % n] for k in range(n))
    if fwd <= rev:
        return fwd, False
    return rev, True


def build_rings(
    geojson: dict,
    tolerance: float,
    min_area: float,
    min_lat: float,
) -> list[list[QuantizedPoint]]:
    """Build topology-preserving simplified UInt16 rings with zero gaps/overlaps on shared borders."""
    # Pass 1: Collect retained exterior rings in micro-degree key space + Mercator lookup.
    retained_rings: list[list[LonLatKey]] = []
    key_to_mercator: dict[LonLatKey, Point] = {}

    for feature in geojson.get("features", []):
        geometry = feature.get("geometry")
        if not geometry:
            continue

        for raw_ring in iter_exterior_rings(geometry):
            if len(raw_ring) < 3:
                continue
            if max(pt[1] for pt in raw_ring) < min_lat:
                continue

            open_ring = raw_ring[:-1] if raw_ring[0] == raw_ring[-1] else raw_ring
            if len(open_ring) < 3:
                continue

            keys: list[LonLatKey] = []
            projected: list[Point] = []
            for pt in open_ring:
                k = _lonlat_key(pt[0], pt[1])
                if keys and keys[-1] == k:
                    continue
                keys.append(k)
                mp = key_to_mercator.get(k)
                if mp is None:
                    mp = project_mercator(pt[0], pt[1])
                    key_to_mercator[k] = mp
                projected.append(mp)

            while len(keys) > 1 and keys[-1] == keys[0]:
                keys.pop()
                projected.pop()

            if len(keys) < 3:
                continue

            area = polygon_signed_area(projected)
            if abs(area) < min_area:
                continue

            # Normalize winding to positive signed area in screen-oriented Web Mercator
            # so PathFillType.NonZero never punches holes for enclaves (e.g. Lesotho).
            if area < 0.0:
                keys.reverse()

            retained_rings.append(keys)

    # Pass 2: Build undirected vertex adjacency graph to identify pinned topological junctions.
    neighbors: dict[LonLatKey, set[LonLatKey]] = defaultdict(set)
    for ring in retained_rings:
        n = len(ring)
        for i in range(n):
            a = ring[i]
            b = ring[(i + 1) % n]
            if a != b:
                neighbors[a].add(b)
                neighbors[b].add(a)

    junctions = {v for v, nbrs in neighbors.items() if len(nbrs) != 2}

    # Pass 3: Decompose each ring into canonical arcs, simplify & quantize each unique arc once,
    # and stitch rings back together so shared borders use bit-for-bit identical vertices.
    eps_sq = tolerance * tolerance
    open_arc_cache: dict[tuple[LonLatKey, ...], list[QuantizedPoint]] = {}
    closed_loop_cache: dict[tuple[LonLatKey, ...], list[QuantizedPoint]] = {}

    def simplify_open_arc(arc_keys: list[LonLatKey]) -> list[QuantizedPoint]:
        fwd = tuple(arc_keys)
        rev = tuple(reversed(arc_keys))
        if fwd <= rev:
            canonical = fwd
            reversed_dir = False
        else:
            canonical = rev
            reversed_dir = True

        cached = open_arc_cache.get(canonical)
        if cached is None:
            pts = [key_to_mercator[k] for k in canonical]
            simplified = _dp_open(pts, eps_sq) if tolerance > 0.0 else pts
            cached = quantize_open_arc(simplified)
            open_arc_cache[canonical] = cached

        return list(reversed(cached)) if reversed_dir else list(cached)

    def simplify_closed_loop(loop_keys: list[LonLatKey]) -> list[QuantizedPoint]:
        canonical, reversed_dir = _canonical_closed_loop(loop_keys)
        cached = closed_loop_cache.get(canonical)
        if cached is None:
            pts = [key_to_mercator[k] for k in canonical]
            simplified = simplify_closed_ring(pts, tolerance)
            cached = dedupe_closed_ring([quantize_point(x, y) for x, y in simplified])
            closed_loop_cache[canonical] = cached
        return list(reversed(cached)) if reversed_dir else list(cached)

    rings: list[list[QuantizedPoint]] = []
    for ring in retained_rings:
        n = len(ring)
        j_indices = [i for i, v in enumerate(ring) if v in junctions]

        if not j_indices:
            quantized = simplify_closed_loop(ring)
        else:
            stitched: list[QuantizedPoint] = []
            num_j = len(j_indices)
            for k in range(num_j):
                start_idx = j_indices[k]
                end_idx = j_indices[(k + 1) % num_j]
                if start_idx < end_idx:
                    arc_keys = ring[start_idx : end_idx + 1]
                elif start_idx > end_idx:
                    arc_keys = ring[start_idx:] + ring[: end_idx + 1]
                else:
                    # Single junction on this ring (e.g. peninsula touching at one point):
                    # full loop starting and ending at that pinned junction.
                    arc_keys = ring[start_idx:] + ring[: start_idx + 1]

                q_arc = simplify_open_arc(arc_keys)
                if not q_arc:
                    continue
                if stitched:
                    # Drop duplicate junction vertex at arc boundary.
                    stitched.extend(q_arc[1:] if q_arc[0] == stitched[-1] else q_arc)
                else:
                    stitched.extend(q_arc)

            quantized = dedupe_closed_ring(stitched)

        if len(quantized) < 3:
            continue

        q_area = polygon_signed_area(
            [(x / MAX_UINT16, y / MAX_UINT16) for x, y in quantized]
        )
        if q_area == 0.0:
            continue
        if q_area < 0.0:
            quantized.reverse()

        rings.append(quantized)

    if len(rings) > MAX_POLYGONS:
        raise ValueError(f"Polygon count {len(rings)} exceeds limit {MAX_POLYGONS}")

    return rings


def build_country_labels(geojson: dict, min_lat: float) -> list[MapLabelEntry]:
    labels: list[MapLabelEntry] = []
    for feature in geojson.get("features", []):
        props = feature.get("properties") or {}
        lon = props.get("LABEL_X")
        lat = props.get("LABEL_Y")
        if lon is None or lat is None or lat < min_lat:
            continue

        name = clean_label_name(props.get("NAME"))
        if not name:
            continue

        rank = int(props.get("LABELRANK") if props.get("LABELRANK") is not None else 6)
        rank = min(max(rank, 0), 255)
        pop = float(props.get("POP_EST") or 0.0)
        x, y = project_mercator(float(lon), float(lat))
        ux, uy = quantize_point(x, y)

        labels.append(
            MapLabelEntry(
                ux=ux,
                uy=uy,
                kind=LABEL_KIND_COUNTRY,
                rank=rank,
                name=name,
                sort_key=(0, rank, 0, -pop),
            )
        )
    return labels


def build_city_labels(cities_geojson: dict | None, min_lat: float) -> list[MapLabelEntry]:
    if not cities_geojson:
        return []

    labels: list[MapLabelEntry] = []
    for feature in cities_geojson.get("features", []):
        props = feature.get("properties") or {}
        geometry = feature.get("geometry") or {}
        coords = geometry.get("coordinates")
        if coords and len(coords) >= 2:
            lon, lat = float(coords[0]), float(coords[1])
        else:
            raw_lon = props.get("longitude")
            raw_lat = props.get("latitude")
            if raw_lon is None or raw_lat is None:
                continue
            lon, lat = float(raw_lon), float(raw_lat)

        if lat < min_lat:
            continue

        name = clean_label_name(props.get("name"))
        if not name:
            continue

        is_capital = int(props.get("adm0cap") or 0) == 1
        kind = LABEL_KIND_CAPITAL if is_capital else LABEL_KIND_CITY
        scalerank = int(props.get("scalerank") if props.get("scalerank") is not None else 6)
        scalerank = min(max(scalerank, 0), 255)
        pop = float(props.get("pop_max") or 0.0)

        x, y = project_mercator(lon, lat)
        ux, uy = quantize_point(x, y)

        labels.append(
            MapLabelEntry(
                ux=ux,
                uy=uy,
                kind=kind,
                rank=scalerank,
                name=name,
                sort_key=(1, scalerank, 0 if is_capital else 1, -pop),
            )
        )
    return labels


def encode_bmap(
    rings: Sequence[Sequence[QuantizedPoint]],
    labels: Sequence[MapLabelEntry],
) -> bytes:
    if len(labels) > MAX_LABELS:
        raise ValueError(f"Label count {len(labels)} exceeds limit {MAX_LABELS}")

    buf = bytearray()
    buf.extend(MAGIC)
    buf.extend(struct.pack(">HHH", VERSION, FLAGS, len(rings)))
    for ring in rings:
        if len(ring) < 3 or len(ring) > MAX_UINT16:
            raise ValueError(f"Invalid ring vertex count: {len(ring)}")
        buf.extend(struct.pack(">H", len(ring)))
        for ux, uy in ring:
            buf.extend(struct.pack(">HH", ux, uy))

    buf.extend(struct.pack(">H", len(labels)))
    for label in labels:
        name_bytes = label.name.encode("utf-8")
        if not (1 <= len(name_bytes) <= MAX_LABEL_NAME_BYTES):
            raise ValueError(f"Invalid label name length for {label.name!r}: {len(name_bytes)}")
        buf.extend(struct.pack(">HHBBB", label.ux, label.uy, label.kind, label.rank, len(name_bytes)))
        buf.extend(name_bytes)

    return bytes(buf)


def measure_zip_deflated_size(payload: bytes, entry_name: str = "world_map.bin") -> int:
    mem = io.BytesIO()
    with zipfile.ZipFile(mem, mode="w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        zf.writestr(entry_name, payload)
        info = zf.getinfo(entry_name)
        return info.compress_size


def main() -> None:
    parser = argparse.ArgumentParser(description="Build Bedlam world_map.bin from Natural Earth GeoJSON.")
    parser.add_argument("--input", required=True, type=Path, help="Path to ne_50m_admin_0_countries.geojson")
    parser.add_argument(
        "--cities",
        type=Path,
        default=None,
        help="Optional path to ne_50m_populated_places_simple.geojson",
    )
    parser.add_argument(
        "--output",
        default=Path("app/src/main/assets/world_map.bin"),
        type=Path,
        help="Destination path for world_map.bin",
    )
    parser.add_argument(
        "--tolerance",
        type=float,
        default=0.00022,
        help="Douglas-Peucker tolerance in normalized Web Mercator units [0..1] (default: 0.00022)",
    )
    parser.add_argument(
        "--min-area",
        type=float,
        default=1.0e-7,
        help="Minimum polygon area in normalized Web Mercator squared units (default: 1.0e-7)",
    )
    parser.add_argument(
        "--min-lat",
        type=float,
        default=-60.0,
        help="Drop features south of this latitude (default: -60.0, excludes Antarctica)",
    )
    args = parser.parse_args()

    with args.input.open("r", encoding="utf-8") as fh:
        countries_geojson = json.load(fh)

    cities_geojson = None
    if args.cities is not None:
        with args.cities.open("r", encoding="utf-8") as fh:
            cities_geojson = json.load(fh)

    rings = build_rings(
        geojson=countries_geojson,
        tolerance=args.tolerance,
        min_area=args.min_area,
        min_lat=args.min_lat,
    )
    country_labels = build_country_labels(countries_geojson, min_lat=args.min_lat)
    city_labels = build_city_labels(cities_geojson, min_lat=args.min_lat)
    labels = sorted(country_labels + city_labels, key=lambda e: e.sort_key)

    payload = encode_bmap(rings, labels)

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_bytes(payload)

    total_vertices = sum(len(r) for r in rings)
    deflated_size = measure_zip_deflated_size(payload, args.output.name)

    print(f"Wrote {args.output}")
    print(f"  Polygons:       {len(rings)}")
    print(f"  Total vertices: {total_vertices}")
    print(f"  Labels:         {len(labels)} ({len(country_labels)} countries, {len(city_labels)} cities)")
    print(f"  Raw size:       {len(payload):,} bytes ({len(payload) / 1024:.1f} KiB)")
    print(f"  ZIP deflated:   {deflated_size:,} bytes ({deflated_size / 1024:.1f} KiB)")


if __name__ == "__main__":
    main()
