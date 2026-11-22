# Estado del proyecto
**Repo:** github.com/Mikeebox26/vida-saludable (privado, guardado en el proyecto). Kotlin sin androidx, minSdk 26, paquete `com.vidasaludable.app`.
**Build:** GitHub Actions compila en cada PR; al fusionar en main crea Release `v0.2.<run>` con APK. La nube no puede bajar el SDK de Android (403): no compila local, usar CI. Llave fija `keystore/debug.keystore` (se instala encima).
**Celular:** Oppo (ColorOS), Brave y Chrome. Sin computador vinculado al proyecto, pero Mateo ya usa ADB.
**Última versión (2026-11-20):** v0.2.16 — https://github.com/Mikeebox26/Vida-saludable/releases

## Qué hace hoy
- Inicio con tarjetas: Filtros, Uso del tiempo, Agenda con alarma.
- Filtro DNS (VpnService solo DNS, upstream CleanBrowsing Family, SafeSearch/YouTube restringido; bloquea adultos, citas, préstamos, DoH). Solo se apaga con PIN.
- Guardián (AccessibilityService): cierra incógnito, bloquea URLs/palabras, salta anuncios sugestivos y de préstamos en YouTube/FB/IG/TikTok, bloquea apps de citas y préstamos, protege Ajustes con PIN. Bancos nunca: solo ve su nombre.
- Uso del tiempo: % y tiempo por app, límite diario (subir pide PIN). Al agotarse o a mano: modo investigación hasta medianoche (permitidos: navegador sin entretenimiento, llamadas, mensajes/WhatsApp, bancos, mapas — elección de Mateo).
- Bloqueo: HOME inmediato + pantalla gris con frases + killBackgroundProcesses; revisión cada 3 s en modo investigación.
- Control total opcional (device owner vía `adb shell dpm set-device-owner com.vidasaludable.app/.AdminReceiver`, requiere quitar cuentas): apps suspendidas grises con candado, Chrome sin incógnito, VPN fija, sin desinstalar, lock task en alarma. Se quita con PIN.
- Agenda: lee Google Calendar (CalendarContract), alarma a pantalla completa con voz, check tras 5 min, botón de emergencia.
- Compromiso de 30 días: el bloqueo de incógnito y la protección contra desinstalar (admin y control total) se apagan solos a los 30 días, con botón para renovar.
- Filtros > Estado de la protección: diagnóstico y botón "Reiniciar protección". Tras actualizar o encender, si el guardián quedó apagado llega un aviso.
- Actualizador en la app con token fine-grained de solo lectura.

- Capa gris (v0.2.21+): las apps bloqueadas se tapan con una capa de accesibilidad que no deja tocar nada (sin ADB ni quitar cuentas).
- Modo investigación al activarse: reinicia el túnel VPN (borra caché DNS), cierra apps de entretenimiento y bloquea palabras de entretenimiento en la URL.
- Anuncios: YouTube toca "Saltar" en cualquier anuncio; servidores de publicidad bloqueados por DNS (apps y juegos). Botón flotante "Bloquear este anuncio" en YouTube/FB/IG/TikTok: guarda anunciante y dominio, se salta siempre y el dominio se bloquea en la VPN. Lista en Filtros > Anuncios bloqueados.
- Límite: anuncios de YouTube sin botón "Saltar" no se pueden quitar; un anuncio ya bloqueado se esquiva con Atrás.

## Problema abierto
Mateo reporta (v0.2.16) que las apps "siguen abriéndose normal". No verificado aún: ¿instaló 0.2.16?, ¿guardián activo tras actualizar?, ¿modo investigación activo?, ¿activó control total? Restricted settings se resolvió con ADB `appops set ... ACCESS_RESTRICTED_SETTINGS allow`.

## Meta
Detox digital y dejar porno/adicción al celular: que sea muy difícil saltarse los bloqueos (gris con candado, sin poder interactuar), solo navegador para investigar cuando se agota el tiempo, calendario que obliga a cumplir lo planeado.

## Regla de trabajo
Antes de cada tarea nueva, analizar el código de la versión actual (main y última Release) y escribir la causa probable antes de programar.

## Alimentación
- NutritionActivity: perfil (edad, peso, estatura, sexo, enfermedades propias y familiares) → IMC, agua y consejos. Tarjeta "Tu privacidad": mostrar en inicio/voz, modo discreto (no nombra enfermedades), borrar datos.
- Datos ocultos tras guardarlos; verlos o editarlos pide PIN y se ocultan al salir. Routine.kt: aviso de rutina saludable a las 8, 11, 14, 17 y 20 h con el nombre.
- NutritionTips.kt: consejos y recetas según la hora, el clima y el perfil para el inicio y la voz (10:00, 12:30, 16:00). Solo local, allowBackup=false.
- Pantalla de inicio (LauncherActivity + HomeInfo.kt): reloj, búsqueda de Google y widgets propios sin anuncios (widgets pequeños arriba, uno por página, deslizando a los lados con puntos; abajo las 8 apps más usadas de 7 días y la fila fija; apps se abren con LauncherApps y si el teléfono no deja abrir sale un aviso: clima y lluvia de Open-Meteo con ubicación redondeada a ~10 km, vasos de agua con botón +1, consejo/receta de NutritionTips según la hora, agenda de hoy). Fila fija abajo (teléfono, mensajes, navegador, cámara). Deslizar hacia arriba abre el cajón de apps con buscador; bloqueadas grises con candado. Voz (HomeVoiceReceiver) a las 10:00, 12:30 y 16:00 con clima + consejo + agua + próximo evento; no habla en silencio ni en llamada; 🔊/🔇 en el widget.
