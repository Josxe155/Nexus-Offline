# Nexus Offline 0.1.0 — verificación del APK

- Compilación Android `assembleRelease`, `assembleDebug`, `testDebugUnitTest`: exit 0 (Gradle 8.13, Android SDK 36).
- 6 pruebas unitarias: 6 aprobadas, 0 fallos, 0 errores.
- Android Lint vital de producción aprobado.
- APK firmado: Android 12+ (minSdk 31), target 35, versión 0.1.0, `com.nexusoffline.app`, ABI arm64-v8a y x86_64.
- APK de producción no debuggable; firma APK v2 verificada, archivo ZIP íntegro.
- SHA-256 APK: `edbbb1fc9759e23f5dc5eeae48f609dd03f6c74c43eb9f36c7ec0523fe355340`.
- SHA-256 certificado de firma: `0ebd3d621463dcbc5c44d9e8a520be53a47699902ec4051d44df656f6c56478c`.
- Motor nativo LiteRT-LM incluido en ambos ABI; avisos de terceros incluidos.
- Modelo local descargado y comprobado con el hash fijado (343490560 bytes).
- Firebase Auth/Firestore/RTDB comprobados mediante solicitudes reales: datos propios permitidos, anónimos y otros usuarios denegados; limpieza de la cuenta de prueba completada. Véase [informe](FIREBASE-VERIFICATION.md).
- La inferencia en dispositivo Android físico todavía requiere verificación: el emulador de este entorno no dispone de aceleración KVM y no completó el arranque por software. Los motores remotos requieren configurar claves personales de sus planes gratuitos para realizar una prueba real.

Esta es una primera versión instalable para prueba en el dispositivo; no se afirma que todos los casos de uso estén validados físicamente.
