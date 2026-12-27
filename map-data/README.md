# Встроенная нативная карта

Приложение использует Android Canvas, 12 892 тайла WebP 256×256 на зумах 10–14, обзорный атлас, маркеры и кластеризацию. Не нужны интернет, Google Play Services, WebView и ключи API. Зумы 15–18 масштабируют тайлы z14, за пределами исходной области видна координатная сетка. Подложка включает линии дорог, воду, парки и другие объекты, но не полный набор подписей улиц. Данные OSM (ODbL 1.0) из исходной области примерно 46.80–48.40 с.ш., 37.15–39.05 в.д.

- `app/src/main/assets/map/raster`: готовые тайлы и индекс.
- `app/src/main/assets/map/overview.webp`: обзорный атлас.
- `map-data/source/tiles`: исходные векторные тайлы XYZ для воспроизводимости.
- `map-data/source/legacy`: предыдущая WebView-реализация; не используется и не входит в APK.
- `AppMap.kt`: нативный экран карты и выбор координат.

## Подготовка новых тайлов

При необходимости обновите данные из OpenStreetMap, используя существующие инструменты tilemaker / OpenMapTiles (`config.json`, `process.lua`). Экспортируйте MBTiles в каталог `source/tiles`:
```bash
cd map-data
python export_tiles.py dnr.mbtiles source/tiles
python render_overview.py
python render_native_tiles.py
python test_native_map.py
```
Для последних трёх скриптов нужен Pillow. При изменении области перед рендером удалите старые растровые тайлы. Исходные данные не отправляются на сервер из приложения.
