<div align="center">
  <img src="docs/brand/nexus-offline-banner.svg" alt="Nexus Offline: inteligencia que permanece contigo" width="100%" />
  <br/><br/>
  <a href="https://github.com/Josxe155/Nexus-Offline/releases/latest"><strong>⬇ Descargar APK</strong></a> · <a href="#-primeros-pasos">Primeros pasos</a> · <a href="#-seguridad-y-privacidad">Seguridad</a> · <a href="https://github.com/Josxe155/Nexus-Offline/issues">Reportar un problema</a>
</div>

---

## ⚡ ¿Qué es Nexus Offline?

**Nexus Offline** es un asistente de inteligencia artificial para Android diseñado para seguir disponible durante apagones. Es una aplicación nativa e independiente: no es una página web, no requiere abrir un navegador y no utiliza un servidor propio para la inferencia local.

El modelo se descarga una sola vez, se verifica y permanece en el almacenamiento privado del dispositivo. Después puedes conversar en modo avión, mientras el teléfono tenga batería.

### Funciones

| Función | Descripción |
| :-- | :-- |
| **Conversación local** | Motor de IA en el teléfono, sin enviar el texto a un proveedor externo. |
| **IA en línea opcional** | Selección de motores externos con conexión y claves personales configuradas en el dispositivo. |
| **Historial** | Conversaciones persistentes, nuevas conversaciones y eliminación controlada. |
| **Voz** | Dictado en el dispositivo y lectura de respuestas cuando Android dispone de paquetes de voz locales. |
| **Ahorro de batería** | CPU de dos hilos, contexto acotado y respuestas más breves; GPU experimental opcional. |
| **Cuenta y sincronización** | Autenticación, almacenamiento de chats por usuario y estado de cuenta. Puedes usar el modo local sin registrarte. |
| **Actualizaciones** | Consulta diaria de versiones en GitHub y descarga desde la propia aplicación, con verificación de firma. |

## 📱 Primeros pasos

1. Descarga la versión publicada desde [GitHub Releases](https://github.com/Josxe155/Nexus-Offline/releases).
2. Instala el APK en un equipo Android 12 o superior. Android puede pedir permiso para instalar aplicaciones de esa fuente.
3. Abre Nexus Offline y toca **Preparar modo sin conexión** con una conexión Wi-Fi.
4. Espera a que termine la descarga del modelo (aprox. 343 MB). La integridad se comprueba antes de guardarlo.
5. Selecciona **Local**, activa modo avión y escribe un mensaje.

> El modelo local de esta versión es compacto y puede responder con menos precisión que los modelos grandes. La descarga inicial, el registro y la IA en línea sí requieren Internet. Para ahorrar batería, deja CPU y el modo de respuestas breves activados.

## 🧩 Arquitectura

```mermaid
flowchart TD
    A[Aplicación Android nativa] --> B[Modelo local cuantizado]
    B --> C[CPU / GPU experimental]
    A --> D[Historial privado en el dispositivo]
    A -->|Opcional, con conexión| E[Adaptadores de IA en línea]
    A -->|Sincronización opcional| F[Autenticación y bases de datos]
    A -->|Consulta de versiones| G[GitHub Releases]
```

- **Interfaz:** Kotlin y componentes nativos de Android.
- **Inferencia:** motor LiteRT-LM, con un modelo INT4 descargable de 0.6B parámetros para equilibrar capacidad, memoria y consumo.
- **Almacenamiento:** historial local independiente por cuenta; la sincronización en la nube se activa voluntariamente.
- **Distribución:** APK firmado, con paquete `com.nexusoffline.app` y actualizaciones desde Releases.
- **Infraestructura:** Firebase en el proyecto independiente `nexus-offline-ec`, sin funciones de pago ni servidor de inferencia propio.

## 🔐 Seguridad y privacidad

| Recurso | Permisos en producción |
| :-- | :-- |
| Firestore | Denegado por defecto. Cada usuario autenticado solo puede acceder a sus propios chats. |
| Realtime Database | Denegado por defecto. Cada usuario autenticado solo puede acceder a su propia presencia. |
| Credenciales de IA | Introducidas por el usuario dentro de la aplicación y cifradas en Android Keystore. No se almacenan en Firebase ni se publican. |
| Actualizaciones | Se comprueba SHA-256, identificador del paquete, versión y certificado del APK antes de abrir el instalador de Android. |

Las reglas de ambas bases están versionadas en [`firestore.rules`](firestore.rules) y [`database.rules.json`](database.rules.json). Se han comprobado el acceso autorizado y el rechazo del acceso anónimo y de otros UID. Consulta el [informe de verificación](reports/FIREBASE-VERIFICATION.md).

La configuración pública del SDK de Firebase no contiene ninguna clave privada de IA ni secretos de firma. No debes añadir claves personales, credenciales de servicio ni llaves de firma a este repositorio.

## 💸 Gratuito por diseño

Nexus Offline no requiere una suscripción ni un servidor privado para conversar en modo local. La infraestructura remota utiliza el plan gratuito de Firebase y las cuotas gratuitas de los motores opcionales; los límites de cada servicio y la facturación de las cuentas externas dependen de sus respectivos planes. No se habilitan funciones de pago automáticamente.

## 🛠 Desarrollo

Necesitas Android Studio o Android SDK 36, JDK 17/21 y Gradle Wrapper.

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Para generar una actualización de producción, firmar con el **mismo certificado** de la versión anterior. La llave de firma debe permanecer fuera del repositorio. La aplicación consulta versiones publicadas en GitHub; Android exige confirmar la instalación de un APK nuevo.

Para las reglas de Firebase, usar únicamente el proyecto independiente:

```bash
firebase deploy --only firestore:rules,database --project nexus-offline-ec
```

### Estructura

```text
app/                  Aplicación Android nativa
├── src/main/java/     Conversación, modelo local, cuenta y actualizaciones
├── src/main/res/      Tema, icono y recursos de interfaz
└── src/test/          Pruebas unitarias

docs/brand/            Identidad visual de Nexus Offline
reports/               Resultados de verificación
firestore.rules        Reglas privadas de Firestore
database.rules.json    Reglas privadas de Realtime Database
```

## 📦 Versiones y componentes

Las versiones disponibles se publican en [Releases](https://github.com/Josxe155/Nexus-Offline/releases). El modelo local se obtiene de su repositorio original con revisión y SHA-256 fijados. No se distribuyen pesos, claves privadas, ni credenciales en GitHub.

Los créditos y condiciones de LiteRT-LM y del modelo se incluyen en los [avisos de terceros](app/src/main/assets/licenses/) y en el catálogo de modelos. El motor y modelo utilizados respetan sus licencias Apache 2.0. Nexus Offline no es una aplicación oficial de sus desarrolladores.

---

<div align="center">
  <img src="docs/brand/nexus-offline-mark.svg" width="74" alt="Logotipo Nexus Offline" />
  <br/><strong>NEXUS OFFLINE</strong><br/>
  <sub>Conexión opcional. Inteligencia contigo.</sub>
</div>
