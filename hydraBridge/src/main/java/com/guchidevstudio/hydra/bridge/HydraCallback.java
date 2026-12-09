package com.guchidevstudio.hydra.bridge;

/**
 * Respuesta de cualquier llamada de {@link HydraApi}. Siempre se invoca en el
 * hilo principal: se puede tocar la UI directamente desde Sketchware.
 */
public interface HydraCallback {
    /** JSON del resultado (objeto o array según el método). */
    void onResult(String json);

    /** Mensaje del error (red, contenido no disponible, parámetro inválido). */
    void onError(String message);
}
