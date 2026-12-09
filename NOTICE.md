# GuChiDevStudio Hydra — avisos

Copyright (C) 2026 GuChiDevStudio.

Este proyecto es software libre bajo la GNU General Public License v3 (ver `LICENSE`).

## Obras de origen (GPLv3)

GuChiDevStudio Hydra es una obra derivada y modificada de:

- **BitChord** — https://github.com/kushagrasinghx/BitChord (GPLv3).
  Origen de `hydraData/` (capa de datos de YouTube Music, streams, PoToken y letras)
  y de `hydraBridge/src/main/kotlin/.../potoken/PoTokenWebView.kt`.
- **Metrolist** — https://github.com/MetrolistGroup/Metrolist (GPLv3).
  Configuración de build y versión de `innertubex` compartida.

Modificaciones de GuChiDevStudio (2026-12): paquetes renombrados a
`com.guchidevstudio.hydra`, eliminación de interfaz y reproductor, nueva API
`com.guchidevstudio.hydra.bridge.HydraApi` y empaquetado para Sketchware-Pro.

## Dependencias de terceros (sin renombrar, se usan como librerías)

- innertubex (`com.metrolist.innertubex`, MetrolistGroup) — GPLv3
- NewPipeExtractor (`org.schabi.newpipe`) — GPLv3; `Utils.java` parcheado
- Rhino (`org.mozilla.javascript`) — MPL 2.0
- quickjs-kt (`com.dokar.quickjs`) — Apache 2.0
- Ktor, kotlinx, OkHttp, Okio, jsoup, nanojson, protobuf-javalite — Apache 2.0 / MIT
