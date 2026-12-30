# Nexus Offline 0.2.0 — verificación

Fecha: 30 de diciembre de 2026.

- APK nativa Android: paquete `com.nexusoffline.app`, versión 0.2.0 (2), minSDK 28, targetSDK 35, ARM64/x86-64.
- Compilación local: exit 0; 13 pruebas unitarias aprobadas, 0 fallos; análisis lint vital aprobado.
- [GitHub Actions](https://github.com/Josxe155/Nexus-Offline/actions/runs/52850130905): compilación independiente y pruebas aprobadas, restauración de la firma persistente desde secretos y verificación del certificado correctas.
- APK: 41 464 129 bytes; SHA-256 `b91c46e934d90512b8d47004dc6b83b68b68608e3cf3f68173b8d0ad85854caa`.
- Firma APK v2 válida, certificado RSA 3072; SHA-256 `2bfd5f773a997fc1205386124720305895b7c0e4fec49300b7ddf6acf4e7f0de`.
- Modelo ampliado de 1.7B: descarga real de 977 184 032 bytes, SHA-256 `2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8`, coincide con la revisión fijada del repositorio original.
- Firebase: reglas Firestore, RTDB y configuración idénticas a la versión anterior verificada. No se modificaron permisos de producción ni se activó facturación.
- Pendiente: prueba física de la interfaz, latencia, memoria, rendimiento y generación real en modo avión, además de peticiones a servicios externos con claves proporcionadas de forma segura en el dispositivo. Pruebas de enrutamiento no equivalen a llamadas reales.
- La v0.1.0 usó un certificado diferente. Si ya está instalada, respalda o sincroniza tus conversaciones antes de desinstalarla e instalar 0.2.0. Las nuevas compilaciones usan el certificado persistente.
