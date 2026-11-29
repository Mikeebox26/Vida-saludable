# Vida Saludable

App personal de Android para la desintoxicación digital: bloquea sitios para adultos, el modo incógnito y evita que la protección se apague en un momento de impulso.

## Qué hace (versión 0.1)

| Función | Cómo funciona |
|---|---|
| **Filtro de sitios** | Una "VPN local" que solo revisa las consultas DNS dentro del teléfono. Los dominios para adultos reciben "no existe"; el resto se resuelve con el DNS familiar de CleanBrowsing. Fuerza SafeSearch en Google y Bing y el Modo restringido en YouTube. Funciona en todos los navegadores y apps. |
| **Guardián** | Solo mira navegadores, juegos y Ajustes: Android no le entrega nada de bancos, billeteras ni otras apps. Un servicio de accesibilidad que cierra pestañas de incógnito/privadas (Chrome, Brave, Firefox, Edge, Opera, navegador de Oppo…), bloquea apps que solo navegan en privado (Firefox Focus, Tor) sale de páginas con palabras prohibidas y cierra anuncios sexuales en juegos. |
| **Anti desinstalar** | Administrador del dispositivo: no se puede desinstalar sin desactivarlo primero. |
| **Modo bloqueo con PIN** | Con el modo bloqueo, el guardián impide abrir en Ajustes las pantallas que apagan la protección. Se pausa 15 minutos con el PIN, o pidiendo un desbloqueo que llega a las 24 horas. |

| **Anuncios sugestivos** | En YouTube, Facebook, Instagram y TikTok, si un anuncio ("Patrocinado", "Publicidad") trae texto tipo "chat de amor", "chicas solteras" o "citas", lo salta: botón *Saltar*, si no pasa al siguiente contenido, y si sigue sale de la pantalla. Las apps de citas y videochat "de amor" se bloquean completas y sus sitios no cargan. |
| **Préstamos y citas** | Apps de préstamos rápidos ("gota a gota" digital) y de citas/videochat se bloquean al abrirlas (o quedan en pausa con control total). Sus anuncios en YouTube y redes se saltan. |
| **Agenda con alarma** | Lee los eventos de Google Calendar del teléfono. A la hora de cada uno muestra el evento a pantalla completa, lo lee en voz alta y no deja salir hasta marcar el check, que se habilita a los 5 minutos (con control total, la pantalla queda fijada). Botón de llamada de emergencia. |
| **Uso del tiempo** | Tiempo y porcentaje de uso de cada app hoy, con un máximo diario por app. Bajar un límite es libre; subirlo o quitarlo pide el PIN. |
| **Modo investigación** | Si una app agota su tiempo, hasta medianoche solo funcionan el navegador (sin YouTube, redes ni juegos), llamadas, mensajes, bancos y mapas. |

El filtro de adultos solo se apaga con el PIN, también desde el aviso de VPN de Android.

Nada sale del teléfono hacia servidores propios. No hay cuentas ni analíticas.

## Instalar en el celular

1. Abre la pestaña **Releases** del repositorio (o **Actions** > última ejecución > `vida-saludable-apk`) y descarga `app-debug.apk` desde el celular.
2. Ábrelo. Android pedirá permitir "instalar apps desconocidas" para el navegador o el gestor de archivos: acéptalo.
3. Abre **Vida Saludable** y sigue los pasos en orden:
   1. **Activar filtro** y aceptar la conexión VPN.
   2. **Hacerlo permanente**: en Ajustes > VPN, toca el engranaje de Vida Saludable y activa *VPN siempre activa* y *Bloquear conexiones sin VPN*.
   3. **Activar guardián**. En Oppo/ColorOS, si aparece "ajuste restringido": Ajustes > Apps > Vida Saludable > menú ⋮ > *Permitir ajustes restringidos*.
   4. **Activar protección contra desinstalar**.
   5. **Crear PIN** (mejor si lo inventa y guarda una persona de confianza) y **Activar modo bloqueo**.
4. En Oppo, permite la actividad en segundo plano (Ajustes > Batería > Vida Saludable) para que el sistema no la cierre.
5. En Chrome y Brave: desactiva *Usar DNS seguro* (Ajustes > Privacidad y seguridad). En Brave, pon Google como buscador.

Las actualizaciones se instalan encima de la versión anterior, porque todas se firman con la misma llave (`keystore/debug.keystore`).

## Instalar en el computador (Windows)

1. En **Releases** descarga `VidaSaludable-Windows-0.2.N.exe` y ábrelo. Windows preguntará si permites cambios: responde **Sí** (hace falta una vez para proteger los navegadores y el DNS).
2. Si Windows SmartScreen dice "Windows protegió su PC": **Más información** > **Ejecutar de todas formas** (pasa porque el instalador no está firmado con un certificado de pago).
3. Al abrirse, crea el **PIN** (mejor si lo guarda otra persona).
4. En la pestaña **Agenda**, pega la "Dirección secreta en formato iCal" de tu Google Calendar (calendar.google.com > Configuración > tu calendario > Integrar el calendario).
5. En **Uso del tiempo**, pon límites a los programas que te quitan tiempo.

Qué hace: filtro de adultos por DNS (mismo filtro del celular), Chrome/Brave/Edge/Firefox sin incógnito y con SafeSearch y YouTube restringido, cierra pestañas con títulos sexuales, límite diario por programa con modo investigación hasta medianoche, agenda a pantalla completa con voz y "Lo que sí quiero ver". Desinstalar pide el PIN. También hay un `.zip` portátil, pero el instalador es lo recomendado.

## Control total (opcional)

Con Vida Saludable como *propietaria del dispositivo*, las apps bloqueadas quedan en gris con candado (como Bienestar digital), Chrome no deja abrir incógnito, la VPN no se puede quitar desde Ajustes y la app no se puede desinstalar. Se quita desde la app con el PIN.

1. Ajustes > Usuarios y cuentas: quitar temporalmente todas las cuentas (Android lo exige).
2. Con depuración USB: `adb shell dpm set-device-owner com.vidasaludable.app/.AdminReceiver`
3. Volver a agregar las cuentas.

## Actualizar desde la app

La tarjeta **Actualizaciones** busca la última versión en Releases, la descarga y abre el instalador de Android (un toque para confirmar). Como el repositorio es privado, la app necesita una clave de GitHub de solo lectura:

1. En GitHub: Settings > Developer settings > Personal access tokens > **Fine-grained tokens** > Generate new token.
2. Repository access: *Only select repositories* > `vida-saludable`.
3. Permissions > Repository permissions > **Contents: Read-only**. Nada más.
4. Copia la clave (`github_pat_…`) y pégala en la app con *Pegar clave de GitHub*.

## Límites conocidos

- Ninguna app puede quitar anuncios concretos dentro de la app oficial de YouTube o de Instagram. El Modo restringido de YouTube sí se aplica.
- La detección de incógnito usa los textos y botones de cada navegador; si una actualización de Chrome o Brave los cambia, hay que ajustar las frases en `GuardAccessibilityService.kt`.
- Si se arranca el teléfono en modo seguro, las apps instaladas quedan apagadas. Es la salida de emergencia si algo falla.

## Compilar

GitHub Actions compila el APK y el instalador de Windows en cada push (`.github/workflows/build-apk.yml`). En local: `./gradlew assembleDebug` con el SDK de Android instalado; la versión de computador con `SOLO_COMPUTADOR=1 ./gradlew :desktop:run` (no necesita el SDK de Android).

Módulos: `core` (el cerebro compartido: Blocklist, Dns, DnsFilter, ExplicitText, HealthyVideos, Shared), `app` (Android) y `desktop` (Windows).
