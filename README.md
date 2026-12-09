# HyDra

Datos de Metrolist + BitChord (YouTube Music: búsqueda, home, artistas, álbumes,
playlists, radio, streams y letras) como librería sin interfaz para Sketchware-Pro.

- `hydraData/` — capa de contenido (motor de BitChord sobre la innertubex de Metrolist).
- `hydraBridge/` — fachada `com.hydra.bridge.HydraApi` + exportación a librería local de Sketchware.
- Compilar: GitHub → Actions → **HyDra Bridge -> Sketchware** → Run workflow → artifact `hydra-bridge`.
- Uso en Sketchware: [hydraBridge/BRIDGE.md](hydraBridge/BRIDGE.md).
