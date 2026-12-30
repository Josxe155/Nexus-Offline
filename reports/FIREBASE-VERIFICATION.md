# Verificación 2026-12-30
Proyecto independiente `nexus-offline-ec`, app Android `com.nexusoffline.app`.
- Autenticación por correo: creación e inicio de sesión con usuario sintético de prueba, éxito 200.
- Firestore: escritura, lectura y borrado exclusivamente de datos propios; acceso anónimo y acceso de otro UID denegados (403).
- Realtime Database: escritura, lectura y borrado exclusivamente de datos propios; acceso anónimo y acceso a UID ajeno denegados (401).
- Cuenta temporal de QA y documentos eliminados después de la prueba.
- No se activó facturación ni se desplegaron funciones/backend. Reglas bajo control de versiones.
- Modelo local original de LiteRT Community: descarga real de 343490560 bytes, SHA-256 coincide con `ModelCatalog`. No incluye pesos en GitHub.
