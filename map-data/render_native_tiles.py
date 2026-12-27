"""Render offline PNG/WebP tiles from the local OpenMapTiles vector data.
No downloads. The Android app only needs the result and attribution.
"""
import json
import os
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path
import render_overview as base

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets/map"
SOURCE = ROOT / "map-data/source/tiles"
if not SOURCE.exists():
    SOURCE = ASSETS / "tiles"
OUT = ASSETS / "raster"
base.TILE_SIZE = 256
# Soft neutral blue/green palette with major/minor road distinction.
base.LAND.update({"forest":"#c3d7c6", "wood":"#c3d7c6","park":"#c8dcca","residential":"#e7e8e6","industrial":"#dce1ea","farmland":"#e6e9d8"})
base.ROADS.update({"motorway":"#d8a364","trunk":"#d8a364","primary":"#e5bd83","secondary":"#ead4ad","tertiary":"#f2dfba","minor":"#ffffff","service":"#ffffff","rail":"#9fa9ae"})

def render(path):
    relative = path.relative_to(SOURCE).with_suffix(".webp")
    dest = OUT / relative
    dest.parent.mkdir(parents=True, exist_ok=True)
    # JPEG-like WebP reduces packaged size; no server or runtime conversion.
    base.draw_tile(path).save(dest, "WEBP", quality=86, method=2)
    return 1

def main():
    all_paths = []
    levels = {}
    for z in range(10,15):
        paths = sorted((SOURCE/str(z)).glob("*/*.pbf"))
        if not paths: continue
        coords = [(int(p.parent.name),int(p.stem)) for p in paths]
        levels[str(z)] = {"minX":min(x for x,y in coords),"maxX":max(x for x,y in coords),
                          "minY":min(y for x,y in coords),"maxY":max(y for x,y in coords),
                          "count":len(paths)}
        all_paths.extend(paths)
    if not all_paths: raise RuntimeError("No map source tiles")
    OUT.mkdir(parents=True, exist_ok=True)
    with ProcessPoolExecutor(max_workers=min(6,os.cpu_count() or 1)) as workers:
        for i,_ in enumerate(workers.map(render,all_paths,chunksize=20),1):
            if i%1000==0: print(f"{i}/{len(all_paths)}",flush=True)
    (OUT/"index.json").write_text(json.dumps({"tileSize":256,"levels":levels},indent=2)+"\n")
    print(f"Rendered {len(all_paths)} map tiles",flush=True)

if __name__=="__main__": main()
