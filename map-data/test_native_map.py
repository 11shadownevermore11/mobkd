"""Validate all offline raster assets, projection, and all embedded place pins."""
import json
import math
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
raster = ASSETS / "map/raster"
index = json.loads((raster / "index.json").read_text())
bundle = json.loads((ASSETS / "bundle.json").read_text())

def project(lat, lng):
    return (lng + 180) / 360, (1-math.asinh(math.tan(math.radians(lat)))/math.pi)/2

def inverse(x, y):
    return math.degrees(math.atan(math.sinh(math.pi*(1-2*y)))), x*360-180

count = 0
for z, bounds in index["levels"].items():
    z = int(z)
    actual = set((int(p.parent.name),int(p.stem)) for p in (raster/str(z)).glob("*/*.webp"))
    expected = {(x,y) for x in range(bounds["minX"],bounds["maxX"]+1)
                      for y in range(bounds["minY"],bounds["maxY"]+1)}
    assert actual == expected and len(actual) == bounds["count"]
    for x,y in sorted(expected):
        with Image.open(raster/str(z)/str(x)/f"{y}.webp") as im:
            assert im.format == "WEBP" and im.size == (256,256)
            im.load()
    for p in bundle["places"]:
        lat,lng = p["lat"],p["lng"]
        x,y = project(lat,lng)
        assert (int(x*2**z),int(y*2**z)) in actual, (z,p["name"])
        ilat,ilng = inverse(x,y)
        assert abs(lat-ilat) < 1e-8 and abs(lng-ilng) < 1e-8
    count += len(actual)
    print(f"z{z}: {len(actual)} valid WebP tiles, all catalog pins covered")
with Image.open(ASSETS/"map/overview.webp") as im:
    im.load()
    meta = json.loads((ASSETS/"map/overview.json").read_text())
    b = index["levels"][str(meta["zoom"])]
    assert im.size == ((b["maxX"]-b["minX"]+1)*meta["tileSize"],(b["maxY"]-b["minY"]+1)*meta["tileSize"])
assert "OpenStreetMap" in (ASSETS/"map/ATTRIBUTION.txt").read_text()
assert not (ASSETS/"map/index.html").exists()
assert not (ASSETS/"map/tiles").exists()
print(f"OK: {count} tiles and {len(bundle['places'])} places, z10–14, Mercator round-trip")
