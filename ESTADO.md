# Estado del proyecto
Guía para Claude Code: [CLAUDE.md](CLAUDE.md).

**Repo:** github.com/Mikeebox26/vida-saludable (privado, guardado en el proyecto). Kotlin sin androidx, minSdk 26, paquete `com.vidasaludable.app`.
**Build:** GitHub Actions compila en cada PR; al fusionar en main crea Release `v0.2.<run>` con APK. La nube no puede bajar el SDK de Android (403): no compila local, usar CI. Llave fija `keystore/debug.keystore` (se instala encima).
**Celular:** Oppo (ColorOS), Brave y Chrome. Sin computador vinculado al proyecto, pero Mateo ya usa ADB.
**Última versión (2026-11-24):** v0.2.80 — https://github.com/Mikeebox26/Vida-saludable/releases

## Íconos propios de Vida Saludable y sus apps (2026-12-01, pedido de Mateo)
- **AppIcons.kt** (desktop) dibuja con código un ícono por app interna: Vida Saludable (brote con sol), Crece TV, Notas, Agenda,
  Uso del tiempo, Protección, Configuración, Escritorio y Asistente IA. Cuadro redondeado con degradado y símbolo blanco;
  colores fijos (no cambian con el tema). `AppIcons.image(App.X, tamaño)` sirve para cualquier app nueva (ej. Notas como app propia).
- Se usan en: escritorio (Vida Saludable, Crece TV, Notas, Asistente IA y ahora Agenda, Uso del tiempo y Protección, que abren su
  sección), menú lateral de ajustes, ventanas (barra de tareas/Alt+Tab) y bandeja junto al reloj.
- **Esfera de la IA más llamativa**: esfera tipo aurora (fucsia, violeta, azul, menta, naranja) que gira; destello blanco en reposo,
  destello girando al pensar, barras al hablar y micrófono al escuchar (AppIcons.orb/sparkle, usados por AiOrb).
- **.exe e instalador**: `gradlew :desktop:iconos` genera build/iconos/*.ico y *.png (+ muestra.png). CI pasa `--icon vida.ico` a
  jpackage; Inno Setup usa SetupIconFile y copia los .ico a {app}\iconos (el acceso "Crece TV" del menú Inicio usa crece-tv.ico).
- **APK**: ícono adaptativo nuevo con el mismo brote con sol (ic_launcher_foreground/background).

## Versión de computador (Windows, 2026-11-29)
- Módulos: `core` (Kotlin puro compartido: Blocklist, Dns, DnsFilter, ExplicitText, HealthyVideos, Shared con frases, PIN, tiempos de agenda), `app` (Android, usa core) y `desktop` (Windows, Swing + JNA, usa core). Cambiar algo en core cambia las dos apps.
- CI: job `windows` (windows-latest) compila con `SOLO_COMPUTADOR=1`, empaqueta con jpackage (Java incluido) y crea instalador con Inno Setup (`desktop/instalador.iss`). La Release lleva APK + `VidaSaludable-Windows-<versión>.exe` + zip portátil.
- Hace: DNS propio en 127.0.0.1:53 con DnsFilter (respaldo CleanBrowsing en el adaptador), políticas HKLM de Chrome/Brave/Edge/Firefox (sin incógnito/invitado/Tor, SafeSearch, YouTube estricto, sin DoH), cierra pestaña (Ctrl+W) si el título es sexual, uso por programa y límite diario (subir/quitar con PIN), modo investigación hasta medianoche (cierra programas que no son navegador/estudio/llamadas; WhatsApp bloqueado), pantalla gris con frase, agenda por enlace iCal secreto de Google Calendar con alarma a pantalla completa y voz de Windows, "Lo que sí quiero ver", PIN. Tarea programada (al iniciar sesión y cada minuto, con privilegios altos). Desinstalar pide PIN. Ajustes en C:\ProgramData\VidaSaludable.
- Límites honestos: un administrador puede matar la app desde el Administrador de tareas (vuelve en 1 minuto; el DNS familiar y las políticas siguen puestas). No hay cuarentena de fotos de WhatsApp en PC, ni rutinas, ni compromiso de 30 días todavía. Sin firma de código: SmartScreen avisa la primera vez.

## Windows: interfaz y funciones nuevas (2026-11-29, pedido de Mateo)
- Interfaz con color (Theme.kt): menú lateral verde, tarjetas, botones de color.
- Pantalla de inicio (HomePanel, Apps.kt): navegadores arriba y solo programas del menú Inicio (Get-StartApps), sin archivos (txt, pdf, enlaces web, desinstaladores, ayudas). En modo investigación salen grises con candado. Se abre a pantalla completa al iniciar sesión (opción) y puede ocultar los archivos del escritorio de Windows (HideIcons).
- Calendario a la derecha (CalendarWidget): días con asuntos marcados; al pasar el cursor sale una ventanita con asuntos y hora. Las alarmas siguen igual (AlarmWindow).
- Sitios bloqueados también como política URLBlocklist en Chrome/Brave/Edge y WebsiteFilter en Firefox (se importan con un .reg). Incógnito inhabilitado (gris).
- Google (Google.kt): inicio de sesión OAuth de escritorio (PKCE, 127.0.0.1) con openid/email, drive.appdata y youtube.readonly. Ajustes en la carpeta privada appDataFolder, se guardan cada hora. Necesita un ID de cliente del dueño: secretos GOOGLE_CLIENT_ID/GOOGLE_CLIENT_SECRET en GitHub o pegarlo en Cuenta y PIN.
- Abrir enlaces (Win.openUrl, v0.2.116+): se escribe un acceso directo `abrir.url` en C:\ProgramData\VidaSaludable y se abre con explorer.exe. Antes se pasaba la URL directa a explorer.exe y con la URL larga de Google se abría el Explorador de archivos en vez del navegador.
- Google Cloud (2026-11-30): proyecto `vida-saludable-516403` en la cuenta de Mateo, APIs Calendar/Drive/YouTube activadas, pantalla de permisos "Vida Saludable" (usuarios externos, estado **Prueba**, Mateo como usuario de prueba) y cliente OAuth "App de escritorio" (Vida Saludable Windows). El ID y el secreto van en los secretos de GitHub, nunca en el código. En Prueba Google vence el permiso cada 7 días: la app cierra la sesión sola y vuelve a pedir "Iniciar con Google". Para clientes: publicar la app (requiere página de privacidad) y luego verificación de Google por calendar.readonly. El celular no usa esto: la agenda lee el calendario de la cuenta del teléfono.
- YouTube sano (YouTube.kt, YouTubePanel): búsqueda con la API oficial (safeSearch estricto, 4-20 min o más de 20, filtro ExplicitText), temas y canales favoritos guardados en la cuenta; los videos se abren en Edge modo app (embed). Abrir youtube.com en el navegador cierra la pestaña y abre YouTube sano.
- Actualización sola (Updater.kt): cada 6 h revisa la última Release, baja VidaSaludable-Windows-*.exe y lo instala en silencio. Mateo eligió hacer público el repositorio (token opcional si vuelve a ser privado).

## Windows: escritorio propio y Crece TV (2026-11-29)
- Escritorio Vida Saludable (DesktopWindow): ventana sin bordes del tamaño del área de trabajo (la barra de tareas queda), detrás de los programas (SetWindowPos HWND_BOTTOM y luego Progman/WorkerW más abajo). Íconos estilo Windows (doble clic) solo de accesos directos a programas del escritorio de Windows (.lnk a .exe o apps de la Tienda; sin archivos ni carpetas), más Vida Saludable, Crece TV y "Todos los programas". El acceso directo de YouTube se reemplaza por Crece TV. Calendario y hora a la derecha. Se muestra al iniciar (opción en "Escritorio").
- Crece TV (CreceWindow + CrecePanel, nombre elegido por Mateo): programa aparte con su ventana e ícono (también acceso en el menú Inicio con `--crece`). No se llama YouTube; los videos vienen de YouTube (API, búsqueda segura) y se ven en Edge modo app. Abrir youtube.com abre Crece TV.
- No se reemplazó explorer.exe como shell (se pierde barra de tareas/menú Inicio y si falla queda pantalla negra).

## Windows: Claude como asistente (MCP, 2026-11-29)
- Conector MCP local: `VidaSaludable-Claude.exe` (segundo lanzador de jpackage, `--mcp`) habla JSON-RPC por stdio y reenvía a la app abierta por 127.0.0.1:47623 (Assistant.kt, McpServer.kt, Json.kt).
- Botón "Conectar con Claude" (Cuenta y PIN) agrega `vida-saludable` a `%APPDATA%\Claude\claude_desktop_config.json` (respaldo en claude_desktop_config.respaldo.json). Requiere Claude Desktop y reiniciarlo.
- Herramientas: estado, listar/abrir programas, agenda, buscar en Crece TV, abrir ventanas, uso del tiempo, poner límite (solo igual o más bajo), modo investigación, agregar tema o palabra prohibida, decir en voz alta, alarma de prueba.
- Límite a propósito: Claude NO puede apagar la protección, subir/quitar límites, habilitar incógnito ni desinstalar (no existen esas herramientas; siguen con PIN).

## Crece TV, escritorio y esfera de IA (2026-11-29, pedido de Mateo)
- **Crece TV** solo tiene "Recomendados" (por defecto), "Recientes" y la búsqueda, llenos con los temas configurados (⚙ Mis temas) para limpiar el algoritmo. Busca sin cuenta con el buscador público de YouTube (youtubei/v1/search) en modo restringido (cookie PREF f2=8000000 y el DNS a restrict.youtube.com); la API oficial queda de respaldo. Nunca Shorts (menos de 3 min) ni títulos sexuales. El video se abre con el reproductor incrustado (Edge en modo app) encima de la ventana. Límite: YouTube puede poner algún anuncio en el reproductor; la app no bloquea anuncios (función quitada a pedido).
- **Escritorio**: muestra todos los programas (accesos del escritorio + menú Inicio) con su ícono real: logo de apps de la Tienda (AppxManifest), ícono del .exe sin flecha, o el del acceso. Los íconos se achican si no caben. Win+D o "Mostrar escritorio" muestran el escritorio Vida Saludable (vigilancia cada 0,7 s y restaurar al minimizar). Oculta los íconos del escritorio de Windows al momento (WM_COMMAND 0x7402 + HideIcons). Fondo propio con clic derecho > "Cambiar fondo…". No reemplaza explorer.exe como shell (se perdería la barra de tareas y, si falla, queda pantalla negra).
- **Palabras prohibidas** ocultas en pantalla: se agregan en un campo oculto; verlas o quitarlas pide PIN.
- **Ajustes** solo se abren desde el ícono de Vida Saludable (escritorio, bandeja o menú Inicio); tras instalar o actualizar arranca con `--fondo`.
- **Esfera de IA** (AiOrb.kt, Ai.kt, Listen.kt): esfera animada abajo a la derecha; clic = conversación escrita, "Hablar en vivo" (o clic derecho) = escucha con el reconocimiento de voz de Windows en español, responde con voz y vuelve a escuchar hasta "adiós". Usa Claude (claude-opus-5-5, esfuerzo bajo) con el SDK oficial anthropic-java y las mismas herramientas del conector (Assistant.TOOLS). Necesita una clave de API de Anthropic (console.anthropic.com, pago por uso), guardada solo en el PC y no respaldada en Google. Sin herramientas para apagar filtros, subir límites, incógnito ni desinstalar.

## Windows: perfiles de varias personas (2026-12-01, pedido de Mateo)
- Varias personas usan la app en el mismo computador. Hay una sesión activa (la última usada) y en Configuración > Perfiles
  se ve la lista, se cambia de perfil y se agregan o borran perfiles. El nombre del perfil activo sale en el menú lateral.
- Cada perfil guarda lo suyo en `C:\ProgramData\VidaSaludable\perfiles\<n>.properties`: cuenta (correo y contraseña o Google),
  agenda, notas, límites por programa, uso del día, modo investigación, tema, fondo, Crece TV y preferencias del asistente.
  Del equipo (uno para todos, en `ajustes.properties`): PIN, protección, palabras y sitios prohibidos, claves de IA, ID de cliente
  de Google, actualizaciones. Al abrir la versión nueva, lo que había pasa solo al perfil 1 (Config.kt, `PROFILE_KEYS`).
- Seguridad (Profiles.kt): cambiar a otro perfil pide la contraseña de ESE perfil, entrar con SU Google (Google.identify, no
  guarda nada) o el PIN. Agregar o borrar perfiles pide el PIN. Con el modo investigación activo, cambiar de perfil pide el PIN
  (no sirve para escapar del tiempo agotado). Restaurar el respaldo de Google con varios perfiles no cambia el PIN ni las listas.
- Al cambiar de perfil la app se reabre (Win.restartApp) para cargar todo con los datos de esa persona. Solo la agenda del
  perfil activo suena.
- Celular: no tiene perfiles; Android ya trae "Usuarios" del sistema, aunque en Oppo/ColorOS suele estar limitado.

## Escritorio Vida Saludable siempre (2026-12-01, pedido de Mateo)

- Ya no se puede apagar el escritorio propio (se quitaron las casillas). La guardia revisa cada 250 ms.
- Además, el fondo de Windows pasa a ser la misma imagen del escritorio Vida Saludable (colores del tema o la imagen
  elegida) e íconos ocultos: si Windows muestra su escritorio un instante (al encender, Win+D, "Mostrar escritorio"),
  se ve igual. Solo con "Usar el fondo de Windows" (menú del escritorio) se deja el fondo original.

## Íconos para todos los programas (2026-12-01)

- Algunos programas salían sin ícono. Ahora se prueban, en orden: el ícono del Explorador (con y sin "solo ícono"),
  el del acceso o el .exe, y por último SHGetFileInfo (también para apps de la Tienda por PIDL). Los bitmaps sin
  transparencia ya no se descartan. Se borra la caché de íconos una vez (versión 3) y hay más tiempo para sacarlos.

## Actualizar con el botón, más seguro (2026-11-29)

- Mateo tocó "Buscar actualizaciones" y no se actualizó (sin registro a la vista). Ahora el instalador corre con un
  guion aparte (`actualizar.cmd`): espera a que la app se cierre, cierra cualquier copia, instala en silencio con
  registro (`C:\ProgramData\VidaSaludable\instalacion.log`) y vuelve a abrir la app. Si al abrir la versión sigue
  igual, la app lo avisa y muestra el enlace de Releases.

## Crece TV: reproductor en el panel y sin barra de Edge (2026-11-29)

- El video se ve primero en el panel derecho de Crece TV; desde ahí la persona elige pantalla completa (botón o doble
  clic) o ventana emergente. "Volver" sale de pantalla completa; en el panel, la X cierra el video.
- Edge dibuja su propia barra de título aunque se le quiten los estilos. Ahora la ventana de Edge vive dentro de un
  marco nativo propio (java.awt.Canvas): dentro de Crece TV y, en la ventana emergente, dentro de un JWindow sin
  bordes y siempre encima. Edge se corre hacia arriba lo que mide su barra (la página informa outerHeight − innerHeight)
  y el marco la recorta. Ventana emergente por defecto: 340×191 abajo a la derecha, encima de la barra de tareas.
- Colores del tema también en el escritorio propio (por defecto los colores del tema; menú: imagen propia o fondo de
  Windows), el menú lateral y las alarmas.

## Voz: leía "dilo con acento colombiano" (2026-12-04, reportado por Mateo)
- Causa: `Gemini.ttsBody` ponía la instrucción "Dilo con acento colombiano, cálido y claro:" delante de cada trozo de
  la respuesta, y la voz de Gemini la decía en voz alta entre trozos (y cortaba partes del mensaje).
- Arreglo: a la voz se le manda solo el texto que hay que decir. El español de América lo da `languageCode: es-US`.
  No volver a meter instrucciones de estilo en el texto del TTS.

## Notas como app propia (2026-12-01, pedido de Mateo)
- Notas ya no es una sección de la ventana principal: es una app de Vida Saludable como Crece TV (NotesWindow.kt): su
  ventana "Notas", ícono amarillo de libreta en el escritorio propio y en el menú del escritorio ("Abrir Notas").
  Dentro: NotesPanel (día a día, agenda del día, notas con hora y check, "Organizar mi día con IA"). Las notas siguen
  siendo de cada perfil.
- Idea de fondo de Mateo: Vida Saludable es un entorno donde la IA puede usar todas las apps internas. El asistente:
  `abrir` (notas/crece/...), `abrir_notas` (en una fecha), `crear_nota` con `mostrar=si` abre la app en ese día; la
  ventana se refresca sola cuando la IA cambia notas.

## Voz: frase repetida y ruido de radio (2026-12-01, reportado en v0.2.122)
- Causa probable: la instrucción larga de acento se mandaba antes de cada frase y la voz nueva de Gemini la leía en voz
  alta (frase repetida); y el audio se tocaba siempre como PCM a 24 kHz sin mirar su tipo (si llega otro formato o
  frecuencia suena como radio dañada; un tamaño impar también cortaba la frase).
- Arreglo: instrucción corta con dos puntos ("Dilo con acento colombiano, cálido y claro: …"), `decodeAudio` lee el
  tipo (L16 con su rate, o WAV) y descarta lo que no sea PCM; un audio mucho más largo que el texto se descarta y
  habla Windows; `Mic.play` usa la frecuencia real y un tamaño par. Transcripción con Flash (no Lite) y se ignoran
  frases inventadas por ruido. Pausa de 0,4 s antes de volver a escuchar (eco).
- Nueva opción "Voz de Windows" en el selector (y "cambia a la voz simple"): la más simple, sin internet.

## Notas, voces y agenda completa en el asistente (2026-12-01, pedido de Mateo)
- **Notas** (Notes.kt, NotesPanel.kt, sección "Notas" en la ventana principal): un día a la vez (Anterior/Hoy/Siguiente)
  con la agenda de ese día arriba, notas con hora opcional, check de hecha y borrar. "Organizar mi día con IA" junta
  agenda y notas en un plan por horas. Se guardan en los ajustes (clave `notas`) y van en el respaldo de Google.
  El asistente tiene `crear_nota`, `leer_notas`, `marcar_nota` y `borrar_nota` (entiende hoy, mañana, el viernes, AAAA-MM-DD).
- **Agenda completa**: la herramienta `agenda` lee desde una fecha y N días (1 a 60) con hora de inicio y fin, lugar,
  detalles y las notas de cada día (Agenda.between: si sale de lo ya bajado, lee Google Calendar directo). Se apoya en
  el inicio de sesión con Google; no hay "Conectar con Google" ni iCal en la interfaz.
- **Voces**: además de Kore, Aoede (mujer suave), Puck (hombre alegre) y Charon (hombre grave). Selector "Voz" en la
  esfera (dice una frase de prueba) y herramienta `cambiar_voz`. Se guarda en `ia_voz`. Solo con Gemini; con Claude se usa la voz de Windows.
- **Acento latino** (pedido: sonaba norteamericana): Gemini TTS recibe `languageCode: es-US` (si el modelo no lo acepta se
  repite sin él) (la instrucción de acento se quitó el 2026-12-04: la voz la leía). La voz de
  Windows (respaldo) elige primero una voz es-MX/es-US/es-CO…; si Windows no tiene ninguna voz en español, lee con una voz
  en inglés: instalar "Español (México)" en Configuración > Hora e idioma > Voz.

## Gemini 404, rapidez y acciones de la IA (2026-12-01, pedido de Mateo)
- **Causa del 404**: Google apagó los Gemini 2.0 (1 jun 2026) y desde el 18 sep 2026 los 2.5 solo sirven a quien ya los
  usaba; a una clave nueva le responden 404. La lista fija de modelos (2.5/2.0) terminaba en 404. Ahora `Gemini.kt` lee
  la lista de modelos de la clave (ListModels, una vez) y elige el Flash más nuevo (p. ej. gemini-3.8-flash o
  gemini-flash-latest); para transcribir y buscar usa el Flash-Lite más nuevo. Un modelo que da 404 se anota y no se
  vuelve a probar; si todos fallan se informa "saturado" antes que 404 y se relee la lista una vez.
- **Rapidez**: en Gemini 3+ se pide `thinkingLevel: minimal` (2.5: `thinkingBudget 0`; si el modelo no lo acepta se
  repite sin él), sin temperatura en 3+, respuestas de 1024 tokens, transcripción y búsqueda con Flash-Lite, el
  micrófono corta tras 0,85 s de silencio (antes 1,1 s), ya no se pierden intentos con modelos muertos, y la voz
  natural (Flash-Lite TTS primero) se pide frase por frase: suena la primera mientras se prepara la siguiente.
- **Acciones nuevas** (Assistant.kt, Browser.kt): `abrir` entiende Crece TV ("crecer tv"), escritorio, programas,
  protección, uso del tiempo, agenda y configuración (abre esa sección de la ventana principal);
  `buscar_en_navegador` abre Brave, Chrome o Edge con Google + SafeSearch; `abrir_pagina` abre una dirección.
  Respetan los filtros: búsquedas sexuales y sitios bloqueados no se abren, y en modo investigación no se abre
  entretenimiento. El navegador se lanza a través del Explorador (archivo abrir-navegador.cmd en
  C:\ProgramData\VidaSaludable) para que no corra como administrador.
- La IA sigue existiendo solo en Windows (el celular no tiene asistente).

## Gemini saturado (2026-11-29)

- Con v0.2.103 Gemini respondía "alta demanda" (503/429). Ahora `Gemini.generate` reintenta el modelo elegido,
  luego prueba otros (Flash, Flash-Lite, 2.0) y, si todos están ocupados, espera 4 s y da otra vuelta. Si aun así
  falla, el mensaje dice en español que Gemini está saturado (o que se acabó la cuota gratis). Al pegar la clave,
  si Gemini está saturado la clave se guarda igual (Google la aceptó).

## Windows: mini reproductor, subtítulos abajo, inicio de sesión e IA probada (2026-11-29, pedido de Mateo)

- **Crece TV**: al tocar un video, el video llena toda la ventana (sin lista ni "más videos"). Sin controles de YouTube:
  la página propia tapa el video y muestra botones con íconos al mover el ratón (volver, anterior, pausa/play,
  siguiente, subtítulos, ventana emergente y barra de avance). En pausa el video se tapa para que no salgan las sugerencias de YouTube.
- **Ventana emergente** = mini reproductor sin barra de título, siempre encima (se reafirma cada 1,5 s), con solo
  volver a la app, anterior, pausa/play y siguiente. Se mueve arrastrando el video y se agranda con la esquina (16:9).
- **Subtítulos fuera del video** (Captions.kt + SubtitleBar.kt): la app baja el texto de YouTube (cliente ANDROID_VR,
  respaldo: página del video; traducidos con `tlang` si hace falta) y lo muestra en una franja debajo del video; con
  la ventana emergente, en una barra pegada debajo que la sigue. Si YouTube no da el texto, vuelven a verse dentro del video.
- **Pestañas nuevas**: Documentales (más de 20 min), En vivo (filtro de YouTube "en vivo") y Audiolibros, de los temas de "Mis temas".
- **IA**: la causa de "No pude conectarme" era que Gemini rechaza (400) herramientas con `properties` vacío; ahora
  esas herramientas van sin `parameters`. En 2.5 Flash se apaga el pensamiento (respuestas rápidas). Al pegar la clave
  se hace una conversación de prueba real y, si falla, se muestra lo que dijo Google. Nuevo símbolo: burbuja de chat.
- **Agenda**: se quitaron "Conectar con Google" y el enlace iCal; el calendario sale de la cuenta de Google.
- **Inicio**: pantalla con imagen del propósito, correo y contraseña (cuenta local, PBKDF2) y "Iniciar con Google".
  Google pide primero lo básico y después, en un segundo paso, el permiso del calendario. Facebook ya no aparece.

## Actualizaciones sin clave de GitHub (2026-11-29)
- El repositorio es público: el celular y el computador ya **no piden token de GitHub**. `Releases.kt` (core) lee la última versión de la API sin clave y, si GitHub limita las consultas, de la redirección de github.com/<repo>/releases/latest. La descarga usa el enlace público `releases/download/<tag>/<archivo>`. Se quitaron el campo de token (Windows) y "Pegar clave de GitHub" (Android).
- Asistente: la tarjeta para pegar la clave ya no se repite en cada mensaje.
- Computer use no puede hacer clic en la app de Windows (corre como administrador; Windows bloquea la entrada de otros programas). Las pruebas en el PC de Mateo las hace él; se pueden ver capturas.

## Windows: reproductor dentro de la app, temas y bienvenida (2026-11-29, v0.2.97 → siguiente)
- **Títulos rotos** ("BFPor quA9…"): el título iba en la dirección dentro de un .cmd y Windows se comía los `%C2%`. Ahora el título nunca va en la dirección: la página pregunta a la app (`/estado`).
- **Reproductor dentro de Crece TV** (Player.kt): videos a la izquierda (2 columnas) y a la derecha el reproductor sobre un fondo de color. La ventana de Edge (modo app, perfil propio) se mete dentro de la ventana de Crece TV con SetParent; botón "Ventana emergente" (en la app y en la barra del reproductor) la saca como ventana flotante encima de todo, que se mueve y cambia de tamaño; "Volver a la app" la regresa. Al cambiar de video no se abre otra ventana (la página consulta cada 0,6 s).
- **Temas de color y modo oscuro** (Theme.PALETTES, Configuración → Apariencia): Verde (por defecto), Azul, Morado, Turquesa, Naranja, Rosado, Grafito + modo oscuro. Se aplican al reabrir (botón "Aplicar y reabrir").
- **Íconos como en Windows** (Apps.kt, VsIco.Shell): se pide al Explorador el mismo ícono que muestra (IShellItemImageFactory, 96 px con transparencia) para cada app del menú Inicio (`shell:AppsFolder\AppID`) y cada acceso directo; si falla, el método anterior.
- **Bienvenida** (Welcome.kt): al abrir la app sin sesión, lo primero es "Continuar con Google" o "Continuar con Facebook" (o "Ahora no"). Google guarda/recupera los ajustes; Facebook (OAuth PKCE, puerto fijo 53682, `FACEBOOK_APP_ID` en secretos de GitHub) solo identifica. Ambos necesitan que el dueño cree el cliente OAuth una vez.
- **Asistente listo al pegar la clave** (Gemini.setup): comprueba la clave, elige el mejor modelo que permite, activa la voz natural si está y muestra la esfera. Solo guarda la clave si funciona. "Cuenta y PIN" ahora se llama "Configuración".

## Windows: Gemini, reproductor propio y más bloqueos (2026-11-29, pedido de Mateo)
- **Íconos dibujados** (Icons.kt): los emojis salían como cuadritos en Java; ahora todo son símbolos vectoriales (flechas, manos, candado, etc.).
- **Escritorio solo con programas** (Apps.kt): se filtran herramientas de Windows (volumen, Registro, Informar de un problema, carpetas de sistema, .msc/.cpl/.bat, destinos dentro de %WINDIR%, AppIDs de Microsoft Windows). Íconos originales sacados del acceso directo (PrivateExtractIcons → PNG en C:\ProgramData\VidaSaludable\iconos). Cada 45 s revisa el menú Inicio: lo nuevo aparece solo. Íconos propios en el escritorio: Vida Saludable, Crece TV y Asistente IA.
- **Win+D** (DesktopWindow): gancho WinEvent instantáneo que sube nuestro escritorio en cuanto Windows muestra el suyo, y el fondo de Windows se iguala al nuestro para que no se vea negro.
- **Asistente con Gemini** (Gemini.kt, Ai.kt, AiOrb.kt, Mic.kt): si hay clave de Gemini (aistudio.google.com/apikey) se usa Gemini (gemini-2.5-flash con respaldos); si no, Claude. La clave se guarda cifrada con DPAPI (Secret.kt), nunca en el repo ni en el respaldo de Google. Conversación natural, búsqueda en internet (google_search) con las fuentes como botones en el panel (rechaza búsquedas prohibidas), "Puede ver mi pantalla" opcional (captura JPEG 1280 px), voz en vivo: graba el micrófono → transcribe con Gemini → responde con voz natural de Gemini TTS (si falla, voz de Windows). Sigue sin herramientas para apagar filtros, subir límites, incógnito ni desinstalar.
- **Crece TV** (Player.kt, YouTube.kt): el "error 153" era por abrir el video suelto sin página. Ahora la app sirve su propia página en 127.0.0.1 con el video incrustado y se abre en una ventana flotante (Edge modo app, perfil propio) que se mueve y cambia de tamaño. Selector de subtítulos (apagados, español, inglés) que se ven abajo sobre el video y se recuerda. Miniaturas con recorte "cubrir" (ya no se estiran).
- **Búsquedas prohibidas**: el vigilante revisa el título del navegador cada 0,2 s, cierra la pestaña y tapa la pantalla; las búsquedas que empiezan con una palabra prohibida las bloquea el propio navegador (URLBlocklist con `buscador/search?q=palabra*` en Google, Bing, DuckDuckGo, Brave, YouTube, Yahoo, Yandex) y no llegan a mostrar resultados. **Historial** (History.kt): con winsqlite3.dll se borran URLs, visitas, términos de búsqueda y atajos prohibidos de Chrome, Edge, Brave y Firefox; cada navegador se limpia apenas se cierra (con el navegador abierto Windows no deja tocar el archivo).
- **Sitios y enlaces bloqueados extra** (Config.blockedSites → Blocklist.userSites): se pegan enlaces, se bloquean con subdominios en el DNS y en los navegadores. Ver/quitar pide PIN. Se respaldan en Google.
- **Ventanas emergentes y anuncios +18**: políticas DefaultPopupsSetting=2 (Chrome, Brave, Edge), PopupBlocking bloqueado en Firefox, intervención de experiencias abusivas en Chrome/Brave, y en el core se bloquean redes de anuncios pop-up/pop-under que muestran contenido adulto (ExoClick, TrafficJunky, JuicyAds, PopAds, PropellerAds…; también en el celular). **No** es un bloqueador de anuncios general (esa función sigue quitada).
- **Buscar actualizaciones** (Updater.checkFromButton): botón en Inicio, en Cuenta, en el menú del reloj y en el clic derecho del escritorio. Pregunta e instala ahí mismo, sin abrir el navegador.
- **Calendario con Google** (Google.calendarEvents, Agenda.kt): al iniciar sesión se pide el permiso calendar.readonly y se leen los calendarios visibles (solo eventos con hora). El enlace iCal queda como otra opción. Requiere el ID de cliente de Google configurado (una vez).

## Qué hace hoy
- Inicio con tarjetas: Filtros, Uso del tiempo, Agenda con alarma.
- Filtro DNS (VpnService solo DNS, upstream CleanBrowsing Family, SafeSearch/YouTube restringido; bloquea adultos, citas, préstamos, DoH). Solo se apaga con PIN.
- Guardián (AccessibilityService): cierra incógnito, bloquea URLs/palabras, borra búsquedas sexuales al escribirlas y cierra páginas/listas con títulos sexuales (ExplicitText), cierra YouTube Shorts, bloquea apps de citas y préstamos, protege Ajustes con PIN. Bancos nunca: solo ve su nombre.
- Uso del tiempo: % y tiempo por app, límite diario (subir pide PIN). Al agotarse o a mano: modo investigación hasta medianoche (permitidos: navegador sin entretenimiento, llamadas, mensajes/WhatsApp, bancos, mapas — elección de Mateo).
- Bloqueo: HOME inmediato + pantalla gris con frases + killBackgroundProcesses; revisión cada 3 s en modo investigación.
- Control total opcional (device owner vía `adb shell dpm set-device-owner com.vidasaludable.app/.AdminReceiver`, requiere quitar cuentas): apps suspendidas grises con candado, Chrome sin incógnito, VPN fija, sin desinstalar, lock task en alarma. Se quita con PIN.
- Agenda: lee Google Calendar (CalendarContract), alarma a pantalla completa con voz, check tras 2 min, botón de emergencia.
- Compromiso de 30 días: el bloqueo de incógnito y la protección contra desinstalar (admin y control total) se apagan solos a los 30 días, con botón para renovar.
- Filtros > Estado de la protección: diagnóstico y botón "Reiniciar protección". Tras actualizar o encender, si el guardián quedó apagado llega un aviso.
- Actualizador en la app con token fine-grained de solo lectura.

- Capa gris (v0.2.21+): las apps bloqueadas se tapan con una capa de accesibilidad que no deja tocar nada (sin ADB ni quitar cuentas).
- Modo investigación al activarse: reinicia el túnel VPN (borra caché DNS), cierra apps de entretenimiento y bloquea palabras de entretenimiento en la URL.
- Anuncios: función QUITADA por completo (v0.2.8x, pedido de Mateo): ya no se saltan, tapan ni bloquean anuncios ni servidores de publicidad.

## Protección reforzada (2026-11-24)
- ExplicitText.kt: detector de búsquedas/títulos sexuales. Normaliza tildes, letras de otros alfabetos, leetspeak (p0rn, $exo), letras separadas (p o r n), repetidas (pooorn) y %20/+. Niveles: raíces (porn, xvideos, stepsis…), palabras solas (follando, nudes…), combinaciones (palabra sexual + video/persona/adjetivo), frases y nombres de actrices. Buscar ayuda ("dejar el porno") se permite si solo hay palabras generales. Probado con 50 búsquedas trampa y 35 normales (prueba fuera del repo).
- Se aplica a: barra de direcciones, lo que se escribe en buscadores de navegadores, YouTube, redes, Google y tiendas (se borra), y títulos en pantalla (2+ títulos sexuales = Atrás; en juegos 1).
- MediaGuard.kt + NsfwModel.kt: fotos nuevas de WhatsApp/WhatsApp Business/Telegram (MediaStore + estados) se revisan con nsfw_model de GantMan (MobileNet V2, MIT, 24 MB, se descarga en CI con sha256, no está en git). Si es porno/hentai (modo estricto: también "provocativo"): con "Acceso a todos los archivos" se mueve a cuarentena privada (7 días, devolver con PIN); sin él, aviso + ventana de Android para borrar. No detecta gore (no hay modelo confiable en el teléfono), no lee chats, no reporta a WhatsApp (manual).
- YouTube sano: Shorts bloqueados (apagar pide PIN) y al cerrarlos se busca un tema sano; "Lo que sí quiero ver" usa HealthyVideos.TOPICS si el usuario no tiene temas; canales educativos en Lecturas.

## Problema abierto
Mateo reporta (v0.2.16) que las apps "siguen abriéndose normal". No verificado aún: ¿instaló 0.2.16?, ¿guardián activo tras actualizar?, ¿modo investigación activo?, ¿activó control total? Restricted settings se resolvió con ADB `appops set ... ACCESS_RESTRICTED_SETTINGS allow`.

## Meta
Detox digital y dejar porno/adicción al celular: que sea muy difícil saltarse los bloqueos (gris con candado, sin poder interactuar), solo navegador para investigar cuando se agota el tiempo, calendario que obliga a cumplir lo planeado.

## Regla de trabajo
Antes de cada tarea nueva, analizar el código de la versión actual (main y última Release) y escribir la causa probable antes de programar.

## Rutinas saludables y lecturas (reemplazan Alimentación, 2026-11-24)
- Routine.kt + RoutinesActivity: rutinas editables con hora (dientes mañana/almuerzo/noche, ejercicio mañana y noche, agua, pausa activa, leer, celular fuera del cuarto). Aviso con botón "✓ Hecho" y voz. Días limpio, mejor racha, botón "Recaí" y plan de emergencia de 10 minutos.
- ReadingsActivity: 8 libros reales con enlace a editorial/librería (Generación dopamina, Your Brain on Porn, Hábitos atómicos, El poder de los hábitos, Cómo hacer que te pasen cosas buenas, Minimalismo digital, Irresistible, El hombre en busca de sentido) y canales educativos de YouTube (como búsqueda).
- NutritionActivity y NutritionTips se borraron.
- Pantalla de inicio (LauncherActivity + HomeInfo.kt): reloj, búsqueda de Google y widgets propios sin anuncios (widgets pequeños arriba, uno por página, deslizando a los lados con puntos; abajo las 8 apps más usadas de 7 días y la fila fija; apps se abren con LauncherApps y si el teléfono no deja abrir sale un aviso: clima y lluvia de Open-Meteo con ubicación redondeada a ~10 km, vasos de agua con botón +1, rutinas de hoy con días limpio, agenda de hoy). Fila fija abajo (teléfono, mensajes, navegador, cámara). Deslizar hacia arriba abre el cajón de apps con buscador; bloqueadas grises con candado. Voz (HomeVoiceReceiver) a las 10:00, 12:30 y 16:00 con clima + días limpio + próxima rutina + próximo evento; no habla en silencio ni en llamada; 🔊/🔇 en el widget.

### Crece TV: videos que no arrancaban o sin sonido (2026-12-01)
- Causa probable: el reproductor usa un perfil propio de Edge sin "historial" de reproducción, y Edge no deja que un video suene solo sin un clic; YouTube entonces no arranca o arranca en silencio.
- Arreglo: Edge se abre con `--autoplay-policy=no-user-gesture-required` (y sin pausar medios en segundo plano); el reproductor quita el silencio y pone volumen al 100 al empezar; si a los 3 s no arrancó, muestra el botón grande "Toca para reproducir"; si YouTube no deja ver un video fuera de su página, avisa y pasa al siguiente.
- Para que tome las opciones nuevas, el reproductor de Edge debe cerrarse y abrirse de nuevo (basta reiniciar la app tras actualizar).

### Crece TV: subtítulos propios con letras de colores (2026-12-01)
- Los subtítulos ya no se ven nunca dentro del video (se quitó el respaldo de YouTube dentro del reproductor).
- Se dibujan en la app, debajo del video (panel de Crece TV) y debajo de la ventana emergente: letras blancas gruesas (Segoe UI Black) con contorno negro y sombra, sin recuadro, hasta dos líneas.
- La palabra que se está diciendo va en color (amarillo, verde, azul o naranja según la frase). Usa los tiempos por palabra de los subtítulos automáticos; si no hay, reparte la frase parejo.
- El texto sigue saliendo de los subtítulos del video (de ahí sale lo que se dice); si un video no tiene, no se muestra nada.
- Un solo botón de reproducir: se quitó el segundo botón (y el título) de la capa de pausa; cuando el video no está sonando, el video de YouTube se oculta (así no se ve su botón ni su título) y quedan fijos nuestros botones anterior/reproducir/siguiente.
