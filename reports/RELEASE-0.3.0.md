# Nexus Offline 0.3.0 — verificación

30 de diciembre de 2026.

- Motor único multimodal preentrenado: Gemma 4 E2B IT, LiteRT-LM 0.19.0. Descarga real de 2 481 831 936 bytes, SHA-256 `3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415`.
- [Pruebas de inferencia real en CPU](https://github.com/Josxe155/Nexus-Offline/actions/runs/52852437137): 6/6 respuestas de conversación, cálculo, traducción, información factual, código y explicación; 2/2 pruebas de audio e imagen.
  - Hola → «¡Hola! ¿En qué puedo ayudarte hoy?»
  - 17 + 25 → 42.
  - Capital de Ecuador → Quito.
  - Traducción good morning → Buenos días.
  - Función Python doble → return x * 2.
  - Fotosíntesis → explicación de energía luminosa, glucosa y oxígeno.
  - Audio de prueba sintético → «Hola, buenos días. La capital de Ecuador es Quito».
  - Imagen de prueba roja → «La imagen es de color rojo».
- Pruebas unitarias Android: 7/7 aprobadas. Compilación y lint vital aprobados.
- [Compilación independiente y firma en GitHub Actions](https://github.com/Josxe155/Nexus-Offline/actions/runs/52852452290): exit 0.
- APK firmada con el mismo certificado que 0.2.0. SHA-256 APK: `b49f98c73679f057dcc4713664ebd1f226fd1d7a12c401fd57619c0e765ab6f4`; 35 098 673 bytes. Paquete com.nexusoffline.app, versionCode 3, minSDK 28.
- Google Sign-In habilitado en nexus-offline-ec: verificados ID público de cliente OAuth web y huellas SHA-1/SHA-256 persistentes registradas. La aplicación no configura ni escribe en bases de datos. Las reglas de producción no cambiaron.
- Privacidad: historial cifrado mediante Android Keystore; migración de conversaciones existentes; inferencia, dictado e imágenes en dispositivo; sin proveedores externos de texto.
- Pendiente: prueba real del APK en teléfono (interfaz, micrófono, consumo, inicio de sesión real y rendimiento en modo avión). Las pruebas del modelo ejecutaron inferencia en CPU y no constituyen una prueba física de Android.
