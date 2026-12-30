# Nexus Offline 📱⚡
Aplicación **Android nativa**, no PWA, para hablar con una IA durante apagones. Proyecto independiente de Nexus AI y Nexus Chat.

## Funcionalidad
- Motor local LiteRT-LM 0.19.0, CPU de dos hilos por defecto, GPU experimental, Qwen3 0.6B INT4 (343 MB, Apache 2.0). Descarga explícita, SHA-256 fijado, almacenamiento privado. Sin modelo descargado no hay inferencia offline. El modelo no usa Gemini, Groq ni OpenRouter para responder localmente.
- Gemini API (Google AI Studio), Groq y OpenRouter con claves personales cifradas por Android Keystore. Los proveedores requieren internet; sus planes gratuitos tienen cuotas propias. Si no hay internet y se selecciona proveedor en línea, Nexus usa local. OpenRouter restringe el selector a modelos gratuitos. No se comparten claves ni se usan servidores propios.
- Historial local separado por cuenta; Firebase Auth por correo/contraseña; Firestore para sincronización voluntaria; Realtime Database para estado de la propia cuenta. El uso sin cuenta funciona offline. Reglas privadas por UID.
- Reconocimiento de voz Android exclusivamente en dispositivo (si el equipo incluye el paquete offline), lectura mediante voces locales TTS.
- Buscar actualización en GitHub Releases. Compara versión, SHA-256, ID de paquete y certificado APK. Android solicita permiso/confirmación de instalación. Mantener siempre el mismo certificado de firma.

## Compilar
Android Studio o Android SDK 36 + JDK 17/21. `./gradlew :app:assembleDebug` y `./gradlew :app:testDebugUnitTest`. Para publicar, usar firma de release propia; nunca subir el keystore o contraseña. La APK inicial requiere conexión únicamente para el modelo y opcionalmente registro/configuración de proveedores. Tras descargar el modelo, prueba modo avión y reinicio del teléfono.

## Firebase Spark
Proyecto Spark separado `nexus-offline-ec`, app Android `com.nexusoffline.app`; acceso por correo/contraseña y bases Firestore y RTDB. El archivo `app/src/main/assets/firebase-config.json` contiene la configuración pública del SDK (compatible con el formato: `{"projectId":"...","applicationId":"1:...:android:...","apiKey":"...","databaseUrl":"https://..."}`); no usar una clave de Gemini aquí. Publicar solo las reglas de este proyecto: `firebase deploy --only firestore:rules,database --project ID`. No Cloud Functions, no Blaze. Firebase Auth/Firestore conservan caché local según SDK; los chats de invitado no se sincronizan de forma automática.

## Licencias
LiteRT-LM: https://github.com/google-ai-edge/LiteRT-LM (Apache 2.0). Modelo Qwen3 0.6B: https://huggingface.co/litert-community/Qwen3-0.6B (Apache 2.0), descarga original con revisión y hash fijados en `ModelCatalog`. No se distribuyen los pesos en el repositorio. Las voces dependen del motor de Android. APK no incluye claves privadas.
