"""Verify the bundled map assets against every catalog location."""
import json
import math
from pathlib import Path
from PIL import Image
from render_overview import decode

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
MAP = ASSETS / "map"
bundle = json.loads((ASSETS / "bundle.json").read_text())
atlas = json.loads((MAP / "overview.json").read_text())
with Image.open(MAP / "overview.webp") as image:
    width, height = image.size
    image.verify()

def tile(lat, lng, z):
    return int((lng+180)/360*2**z), int((1-math.asinh(math.tan(math.radians(lat)))/math.pi)/2*2**z)

for zoom in (12, 14):
    for place in bundle["places"]:
        x, y = tile(place["lat"], place["lng"], zoom)
        path = ROOT / "map-data/source/tiles" / str(zoom) / str(x) / f"{y}.pbf"
        assert path.is_file(), f"Missing map tile for {place['name']}"
        assert path.stat().st_size > 0
        # Decode sample content to verify that this is a real vector tile, not a placeholder.
        assert list(decode(path.read_bytes())), f"Empty tile for {place['name']}"
for p in bundle["places"]:
    z = atlas["zoom"]
    x, y = tile(p["lat"], p["lng"], z)
    assert 0 <= (x-atlas["x"])*atlas["tileSize"] < width
    assert 0 <= (y-atlas["y"])*atlas["tileSize"] < height
for font in ("NotoSans-Regular","NotoSans-Medium","NotoSans-Italic"):
    assert (ROOT/"map-data/source/legacy/fonts"/font/"1024-1279.pbf").stat().st_size > 0
print(f"OK: {len(bundle['places'])} catalog places, map tiles at z12/z14, overview and Cyrillic glyphs")
