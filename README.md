<div align="center">
<img src="docs/brand/nexus-offline-banner.svg" alt="Nexus Offline" width="100%" />
<br/><br/>
<a href="https://github.com/Josxe155/Nexus-Offline/releases/latest"><strong>Descargar Android</strong></a> · <a href="#primeros-pasos">Primeros pasos</a> · <a href="#privacidad">Privacidad</a>
</div>

## Tu asistente, siempre contigo

Nexus Offline es una aplicación nativa para Android. La inteligencia funciona enteramente en el dispositivo, sin servidores de inferencia ni proveedores de texto en línea. Solo hay un motor de conversación, sin selectores ni nombres de modelos en la interfaz.

- Conversaciones privadas, búsqueda, renombrado, copia y eliminación.
- Respuestas progresivas, lectura en voz alta con las voces locales de Android.
- Entrada de imágenes y dictado procesados por el mismo motor multimodal.
- Inicio de sesión opcional: el chat no necesita cuenta ni conexión.
- Interfaz negra y gris, navegación adaptada a teléfonos y tabletas.

## Primeros pasos

1. Descarga el APK firmado de [Releases](https://github.com/Josxe155/Nexus-Offline/releases).
2. Abre Nexus y selecciona **Comenzar** para la preparación única (2,48 GB; recomendamos Wi-Fi).
3. Una vez preparada la aplicación, activa modo avión y conversa.

Se recomienda Android de 64 bits, 6 GB de memoria RAM como mínimo práctico y espacio libre suficiente. El rendimiento depende del dispositivo y su temperatura. No se promete una equivalencia con asistentes comerciales ejecutados en centros de datos.

## Privacidad

Las conversaciones quedan exclusivamente en el almacenamiento privado del teléfono y se cifran con Android Keystore. No se envían preguntas, fotos, audios ni historiales a servicios externos. Las grabaciones de dictado son temporales en memoria. La cuenta es opcional y solo se utiliza para autenticación; conectarse por primera vez requiere Internet.

Las reglas de producción de [Firestore](firestore.rules) y [Realtime Database](database.rules.json) siguen cerradas. No hay sincronización automática ni nuevas escrituras de chats en las bases de datos de la aplicación. Los datos previamente sincronizados no se eliminan silenciosamente.

## Implementación

Aplicación Kotlin + Android SDK, motor [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM), con un único modelo multimodal de instrucciones [Gemma 4 E2B IT](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm), revisión fijada y validación SHA-256. El modelo es preentrenado, no se presenta como un modelo entrenado desde cero por Nexus.

Las licencias y atribuciones están en [avisos de terceros](app/src/main/assets/licenses). Firebase Authentication solo administra las cuentas opcionales; Firebase no recibe las conversaciones. No se requieren planes de pago ni infraestructura privada.

## Desarrollo

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

La firma persistente de releases se mantiene mediante secretos restringidos de GitHub Actions. El instalador verifica versión, paquete, certificado y SHA-256. Actualizar de v0.2.0 no requiere desinstalación. La v0.1.0 tenía un certificado diferente; respalda tus conversaciones antes de reinstalarla.

[Informes de verificación](reports/) · [Licencias](app/src/main/assets/licenses/) · [Versiones](https://github.com/Josxe155/Nexus-Offline/releases)
