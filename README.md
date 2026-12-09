# HyDra

GuChiDevStudio Hydra: datos (YouTube Music: búsqueda, home, artistas, álbumes,
playlists, radio, streams y letras) como librería sin interfaz para Sketchware-Pro.

- `hydraData/` — capa de contenido de YouTube Music (innertubex + proveedores de letras).
- `hydraBridge/` — fachada `com.guchidevstudio.hydra.bridge.HydraApi` + exportación a librería local de Sketchware.
- Compilar: GitHub → Actions → **HyDra Bridge -> Sketchware** → Run workflow → artifact `hydra-bridge`.
- Uso en Sketchware: [hydraBridge/BRIDGE.md](hydraBridge/BRIDGE.md).

Licencia: GPLv3. Créditos y obras de origen en [NOTICE.md](NOTICE.md).
