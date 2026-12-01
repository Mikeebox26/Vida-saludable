# Vida Saludable — guía para Claude Code

App Android (Kotlin) para la desintoxicación digital: dejar la adicción al celular y a la pornografía, y también proteger a niños. El dueño del proyecto es Mateo; **escribe y responde siempre en español**, con mensajes cortos y explicando con honestidad los límites de Android.

El estado detallado de cada función está en [ESTADO.md](ESTADO.md) y las instrucciones de instalación en [README.md](README.md). Léelos al empezar.

## Reglas de trabajo

- **Antes de cada tarea nueva, analiza primero la versión actual del código** (rama `main` y última Release): lee los archivos implicados y escribe la causa probable antes de programar. No agregues encima a ciegas.
- Al terminar un cambio, actualiza ESTADO.md (y este archivo si cambia algo de fondo).
- Entrega siempre el enlace directo del APK en Releases.
- Futuros clientes usarán la app: la instalación debe ser simple, **sin ADB ni quitar cuentas**. Lo que requiera ADB es solo opción avanzada.
- Objetivo de fondo: que sea muy difícil saltarse los bloqueos y que el teléfono obligue a cumplir lo planeado en el calendario.

## Datos técnicos

- Paquete `com.vidasaludable.app`. Kotlin sin androidx, minSdk 26. Código en `app/src/main/java/com/vidasaludable/app/`.
- **Tres módulos**: `core` (cerebro compartido, Kotlin puro: Blocklist, Dns, DnsFilter, ExplicitText, HealthyVideos, Shared), `app` (Android) y `desktop` (Windows, paquete `com.vidasaludable.desktop`). La lógica que sirva a las dos apps va en `core`, sin nada de Android.
- Versión `0.2.<número de ejecución de CI>`. Última publicada: **v0.2.80** (2026-11-24).
- Compilar: GitHub Actions (`.github/workflows/build-apk.yml`) compila en cada PR; cada merge a `main` publica una Release con el APK y el instalador de Windows (`VidaSaludable-Windows-<versión>.exe`, jpackage + Inno Setup). En local: `./gradlew assembleDebug` con el SDK de Android instalado.
- Firma fija con `keystore/debug.keystore`, así cada APK se instala encima del anterior. No cambiar la llave.
- El modelo de fotos (nsfw_model de GantMan, 24 MB) se descarga en CI con sha256; no está en git.
- Teléfono de Mateo: Oppo (ColorOS). Navegadores: Brave y Chrome. Restricted settings se concedió con `adb shell appops set com.vidasaludable.app ACCESS_RESTRICTED_SETTINGS allow`.

## Cómo debe funcionar

- **Filtro de adultos** (FilterVpnService + Dns + Blocklist): VPN local solo DNS, SafeSearch y YouTube restringido, en todos los navegadores. Siempre activo; solo se apaga con PIN.
- **Incógnito imposible** de usar (GuardAccessibilityService).
- **Búsquedas y títulos sexuales** (ExplicitText.kt): se borran al escribirlos y se sale de páginas con títulos sexuales; resiste trucos (tildes, leetspeak, letras separadas o repetidas).
- **Fotos sexuales en WhatsApp/WhatsApp Business/Telegram** (MediaGuard.kt + NsfwModel.kt): pasan a cuarentena privada. No detecta gore; reportar a WhatsApp es manual.
- **YouTube**: Shorts bloqueados y temas/canales educativos ("Lo que sí quiero ver", HealthyVideos.kt).
- **Uso del tiempo** (Usage.kt): límite diario por app (subirlo pide PIN). Al agotarse, **modo investigación hasta medianoche**: las apps bloqueadas se cierran, se quitan de recientes y se ven grises con candado o tapadas por una pantalla gris con frase de éxito variable, sin poder interactuar. Solo funcionan navegador (sin entretenimiento), llamadas, mensajes, bancos y mapas.
- **Bancos**: nunca se tocan ni se bloquean.
- **Agenda** (Agenda.kt, EventAlarmActivity.kt): eventos de Google Calendar del teléfono a pantalla completa con voz; el check se habilita a los **2 minutos** (`Prefs.EVENT_WAIT_MS`).
- **Voz** (Voice.kt): saludo una vez, recordatorio corto cada 3 min, usa la mejor voz instalada y texto limpio. Si suena robótica: instalar voces de Google TTS en el teléfono.
- **Rutinas saludables** (Routine.kt, RoutinesActivity) reemplazan a Alimentación: dientes, ejercicio mañana/noche, agua, días limpio, botón "Recaí" y plan de emergencia. **Lecturas** (ReadingsActivity): libros reales y canales educativos.
- **Pantalla de inicio propia** (LauncherActivity, HomeInfo.kt) con widgets sin anuncios.
- **Compromiso de 30 días** (Commitment.kt): el bloqueo de incógnito y la anti-desinstalación se apagan solos a los 30 días, renovables.
- **Anuncios: función QUITADA por completo** (pedido 2026-11-24). No volver a agregarla.
- Control total (device owner por ADB, Owner.kt) existe, pero a Mateo le parece demasiado complicado: requiere quitar cuentas.

## Versión de computador (Windows)

- Mismas reglas que el celular con equivalentes de Windows: DNS propio en 127.0.0.1 (DnsFilter), políticas de navegadores en HKLM (sin incógnito, SafeSearch, YouTube estricto, sin DoH), cierre de pestañas con título sexual, límite por programa y modo investigación, agenda por enlace iCal secreto con voz, PIN. Necesita administrador una vez (tarea programada con privilegios altos). Detalle en ESTADO.md.
- Escritorio Vida Saludable (reemplaza al de Windows, Win+D lo muestra; solo programas reales con sus íconos), Crece TV (videos de temas sanos, no se llama YouTube; reproductor propio en 127.0.0.1 con subtítulos, ventana flotante) y esfera de IA abajo a la derecha (Gemini con clave de AI Studio, o Claude; voz en vivo, búsqueda web, ver pantalla con permiso). La IA nunca tiene herramientas para apagar filtros, subir límites, incógnito ni desinstalar.
- **Perfiles** (Profiles.kt): varias personas en el mismo PC, cada una con su cuenta, agenda, notas, límites y uso; PIN y protección son del equipo. Cambiar de perfil pide la contraseña de ese perfil, su Google o el PIN (PIN obligatorio en modo investigación).
- **Claves de IA**: el repo es público. Nunca poner claves en código, CI ni logs: la persona las pega en la app y se guardan cifradas con DPAPI (Secret.kt).
- Ventanas emergentes y redes de anuncios +18 sí se bloquean (protección); un bloqueador de anuncios general sigue quitado.

## Pendiente

- Alternativa al control total (device owner) sin quitar cuentas, apta para clientes.
