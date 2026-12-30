# Nexus Offline 5.0

Publicación: 2026-12-30. APK: [Nexus Offline v5.0](https://github.com/Josxe155/Nexus-Offline/releases/tag/v5.0).

- Modelo único: mismos pesos y SHA-256 que v0.3.0. No hay selección de modelos ni servicios de inferencia externos.
- Android de 64 bits, API 28+, perfil compacto para equipos de 4 GB: contexto 1024, dos hilos CPU, hasta 160 tokens de respuesta, liberación del motor al concluir o cancelar. Inicialización de visión/audio únicamente cuando se solicita.
- Preparación mediante descarga inicial de 2,48 GB, con consentimiento, progreso, reanudación, validación de integridad, notificación y pausa.
- Reconocimiento local optativo de «Hey Nexus» / «OK Nexus» con servicio de micrófono visible; en segundo plano Android puede requerir tocar la notificación.
- Actualizador: verifica paquete, versión, firma, espacio e integridad; Android solicita aprobación. La clave de firma de v0.2 y v0.3 permanece sin cambios.

## Verificación

- [Inferencia real](https://github.com/Josxe155/Nexus-Offline/actions/runs/52861632577): 6/6 texto en español, 2/2 audio/visión, 3/3 perfil compacto. Pico Linux RSS: 1289,59 MiB (1,26 GiB), no una medición de Android.
- Audio sintético de activación: 10/10 frases positivas, 20/20 distractores rechazados en CI.
- [Pruebas y publicación](https://github.com/Josxe155/Nexus-Offline/actions/runs/52861952149): 12 pruebas unitarias, compilación y firma aprobadas. Paquete com.nexusoffline.app, versionCode 500, versionName 5.0.
- SHA-256 APK: e22bd006dd0656a8bc3f5d6c68611d459a86ab9d0db37ac82dabbe5433e108cb. Descarga verificada con SHA256SUMS.txt.
- Reglas Firebase sin cambios.

Pendiente: validar instalación sobre la versión física anterior, inferencia, memoria, velocidad, descarga persistente y reconocimiento de voz en Galaxy A14 de 4 GB. El perfil compacto no garantiza ejecución cuando Android no dispone de memoria suficiente. La versión v0.1.0 utilizaba una firma distinta; no desinstalar sin conservar el historial.
