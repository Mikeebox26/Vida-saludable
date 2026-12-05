/**
 * GANO TRACKER · Prospección Gano Excel
 * Apps Script para Google Sheets + app web para celular.
 *
 * Qué hace:
 *  - "Base de datos": todos los prospectos de todos los usuarios (una fila por persona).
 *  - Una hoja por usuario (solo lectura) con sus prospectos, ordenados por seguimiento.
 *  - "Resumen" (primera hoja, bloqueada): clientes, socios, paquete comprado, pierna del
 *    binario, rechazos y los que no volvieron, por usuario.
 *  - "Base Gano Excel": paquetes, rangos y estados con la siguiente acción sugerida.
 *  - "Usuarios" (oculta): usuario + PIN. El usuario de cada registro lo pone el sistema,
 *    nunca el formulario, y no se puede cambiar desde la app.
 */

const TZ = 'America/Bogota';
const HOJA_DB = 'Base de datos';
const HOJA_RESUMEN = 'Resumen';
const HOJA_USUARIOS = 'Usuarios';
const HOJA_BASE = 'Base Gano Excel';
const HOJA_ORIGINAL = 'Prospección Gano Excel';
const HOJAS_SISTEMA = [HOJA_DB, HOJA_RESUMEN, HOJA_USUARIOS, HOJA_BASE, HOJA_ORIGINAL, 'Resumen (anterior)'];

const COLS = ['ID', 'Fecha registro', 'Usuario', 'Nombre', 'WhatsApp', 'Ciudad/barrio', 'Origen', 'Tipo',
  'Temperatura', 'Estado', 'Último contacto', 'Próximo seguimiento', 'Objeción', 'Producto',
  'Cajas al mes', 'Paquete', 'Pierna', 'Notas'];
const C = {};
COLS.forEach(function (n, i) { C[n] = i + 1; });

const LISTAS = {
  'Origen': ['Familia', 'Amigo', 'Estudio', 'Trabajo', 'Comunidad', 'Redes', 'Referido', 'Negocio'],
  'Tipo': ['Cliente', 'Socio', 'Ambos'],
  'Temperatura': ['Frío', 'Tibio', 'Caliente'],
  'Estado': ['Por contactar', 'Contactado', 'Muestra entregada', 'Presentación vista', 'En seguimiento',
    'Cliente', 'Socio', 'Rechazó', 'No volvió'],
  'Objeción': ['Precio', 'Tiempo', 'Desconfianza', 'No sabe vender', 'Salud', 'Otra'],
  'Producto': ['3 en 1', 'Clásico', 'Schokolade', 'Cápsulas', 'Otro'],
  'Paquete': ['Ninguno', 'Inteligente', 'ESP1', 'ESP2', 'ESP3'],
  'Pierna': ['Izquierda', 'Derecha']
};

const CONSEJOS = {
  'Por contactar': 'Escríbele hoy. Saluda y conecta; no vendas en el primer mensaje.',
  'Contactado': 'Ofrécele una muestra del café. Haz seguimiento en 24 a 48 horas.',
  'Muestra entregada': 'En 2 días pregúntale cómo le pareció. Si le gustó, ofrécele una caja.',
  'Presentación vista': 'Resuelve sus dudas antes de 48 horas y muéstrale números reales, sin prometer ingresos.',
  'En seguimiento': 'Máximo 3 seguimientos espaciados. Si no responde, márcalo como "No volvió".',
  'Cliente': 'Agenda su recompra en 30 días y pídele 2 referidos.',
  'Socio': 'Ubícalo en tu pierna débil y ayúdalo a conseguir sus primeros 5 clientes.',
  'Rechazó': 'Respeta el no y deja la puerta abierta. Vuelve a ofrecer en unos meses solo si hay motivo.',
  'No volvió': 'Envía un último mensaje amable y déjalo descansar 60 días.'
};

/* ───────────────────────── Menú y web app ───────────────────────── */

function onOpen() {
  SpreadsheetApp.getUi().createMenu('Gano Tracker')
    .addItem('1. Configurar / reparar todo', 'configurar')
    .addItem('2. Crear hojas de usuarios nuevos', 'crearHojasUsuarios')
    .addItem('Ver hoja de Usuarios', 'mostrarUsuarios')
    .addToUi();
}

function doGet() {
  return HtmlService.createHtmlOutputFromFile('Index')
    .setTitle('Gano Tracker')
    .addMetaTag('viewport', 'width=device-width, initial-scale=1, maximum-scale=1');
}

function mostrarUsuarios() {
  const sh = SpreadsheetApp.getActive().getSheetByName(HOJA_USUARIOS);
  if (!sh) return;
  sh.showSheet();
  SpreadsheetApp.getActive().setActiveSheet(sh);
}

/* ───────────────────────── Configuración ───────────────────────── */

function configurar() {
  const ss = SpreadsheetApp.getActive();
  ss.setSpreadsheetTimeZone(TZ);

  const usuarios = crearUsuarios_(ss);
  const db = crearBaseDatos_(ss);
  migrarOriginal_(ss, db);
  crearBaseGano_(ss);

  const viejo = ss.getSheetByName(HOJA_RESUMEN);
  if (viejo && !PropertiesService.getDocumentProperties().getProperty('resumenCreado')) {
    viejo.setName('Resumen (anterior)');
  }
  crearResumen_(ss);
  PropertiesService.getDocumentProperties().setProperty('resumenCreado', 'si');

  crearHojasUsuarios();

  [HOJA_RESUMEN, HOJA_DB, HOJA_BASE, HOJA_USUARIOS].forEach(function (n) { proteger_(ss.getSheetByName(n)); });
  usuarios.hideSheet();
  ss.setActiveSheet(ss.getSheetByName(HOJA_RESUMEN));
  ss.moveActiveSheet(1);

  SpreadsheetApp.getUi().alert('Listo. Revisa la hoja "Usuarios" (menú Gano Tracker > Ver hoja de Usuarios) para crear usuarios y PIN. Luego publica la app: Implementar > Nueva implementación > Aplicación web.');
}

function crearUsuarios_(ss) {
  let sh = ss.getSheetByName(HOJA_USUARIOS);
  if (!sh) {
    sh = ss.insertSheet(HOJA_USUARIOS);
    sh.getRange(1, 1, 1, 4).setValues([['Usuario', 'PIN', 'Activo', 'Notas']]).setFontWeight('bold');
    sh.getRange(2, 1, 1, 4).setValues([['Demo', '1234', 'Sí', 'Usuario de prueba: cámbialo o bórralo']]);
    sh.getRange('B:B').setNumberFormat('@');
    sh.setFrozenRows(1);
    sh.getRange('C2:C500').setDataValidation(
      SpreadsheetApp.newDataValidation().requireValueInList(['Sí', 'No'], true).build());
  }
  return sh;
}

function crearBaseDatos_(ss) {
  let sh = ss.getSheetByName(HOJA_DB);
  if (!sh) sh = ss.insertSheet(HOJA_DB);
  sh.getRange(1, 1, 1, COLS.length).setValues([COLS])
    .setFontWeight('bold').setBackground('#1b5e20').setFontColor('#ffffff');
  sh.setFrozenRows(1);
  sh.getRange(2, C['WhatsApp'], sh.getMaxRows() - 1, 1).setNumberFormat('@');
  [C['Fecha registro'], C['Último contacto'], C['Próximo seguimiento']].forEach(function (c) {
    sh.getRange(2, c, sh.getMaxRows() - 1, 1).setNumberFormat('dd/MM/yyyy');
  });
  Object.keys(LISTAS).forEach(function (campo) {
    sh.getRange(2, C[campo], sh.getMaxRows() - 1, 1).setDataValidation(
      SpreadsheetApp.newDataValidation().requireValueInList(LISTAS[campo], true).setAllowInvalid(false).build());
  });
  aplicarColores_(sh);
  return sh;
}

function aplicarColores_(sh) {
  const rango = sh.getRange(2, 1, sh.getMaxRows() - 1, COLS.length);
  const col = function (n) { return columnaLetra_(C[n]); };
  const vencido = '=AND($' + col('Próximo seguimiento') + '2<>"",$' + col('Próximo seguimiento') + '2<=TODAY(),' +
    'ISNA(MATCH($' + col('Estado') + '2,{"Cliente","Socio","Rechazó","No volvió"},0)))';
  const reglas = [
    SpreadsheetApp.newConditionalFormatRule().whenFormulaSatisfied(vencido).setBackground('#fde2e1').setRanges([rango]).build(),
    SpreadsheetApp.newConditionalFormatRule().whenFormulaSatisfied('=$' + col('Estado') + '2="Socio"').setBackground('#ede7f6').setRanges([rango]).build(),
    SpreadsheetApp.newConditionalFormatRule().whenFormulaSatisfied('=$' + col('Estado') + '2="Cliente"').setBackground('#e3f2fd').setRanges([rango]).build(),
    SpreadsheetApp.newConditionalFormatRule().whenFormulaSatisfied('=OR($' + col('Estado') + '2="Rechazó",$' + col('Estado') + '2="No volvió")').setFontColor('#8a8a8a').setRanges([rango]).build()
  ];
  sh.setConditionalFormatRules(reglas);
}

/** Copia a la base de datos las filas que ya existan en la hoja original del formato. */
function migrarOriginal_(ss, db) {
  const orig = ss.getSheetByName(HOJA_ORIGINAL);
  if (!orig || orig.getLastRow() < 2) return;
  if (PropertiesService.getDocumentProperties().getProperty('migrado')) return;
  const datos = orig.getDataRange().getValues();
  const enc = datos[0].map(function (h) { return String(h).trim(); });
  const filas = [];
  for (let i = 1; i < datos.length; i++) {
    const f = datos[i];
    if (!f.join('').trim()) continue;
    const nueva = COLS.map(function (n) {
      const j = enc.indexOf(n);
      return j >= 0 ? f[j] : '';
    });
    nueva[C['ID'] - 1] = nuevoId_() + i;
    nueva[C['Usuario'] - 1] = 'Sin asignar';
    if (!nueva[C['Fecha registro'] - 1]) nueva[C['Fecha registro'] - 1] = new Date();
    filas.push(nueva);
  }
  if (filas.length) db.getRange(db.getLastRow() + 1, 1, filas.length, COLS.length).setValues(filas);
  PropertiesService.getDocumentProperties().setProperty('migrado', 'si');
}

function crearBaseGano_(ss) {
  let sh = ss.getSheetByName(HOJA_BASE);
  if (!sh) sh = ss.insertSheet(HOJA_BASE);
  sh.clear();
  const bloques = [
    ['PAQUETES (precios de referencia 2020-2022: confirmar con el patrocinador)'],
    ['Paquete', 'PV', 'Precio ref. Colombia', 'GEN5 que cobra', 'Binario al inicio'],
    ['Inteligente', 50, 268000, 'No cobra', '10%'],
    ['ESP1', 100, 670000, '20%', '15% por 2 meses'],
    ['ESP2', 250, 1675000, '50%', '16% por 4 meses'],
    ['ESP3', 500, 3350000, '100%', '17% por 6 meses'],
    [''],
    ['RANGOS (referencia 2020)'],
    ['Rango', 'PV personal', 'GCV pierna de pago', 'Semanas seguidas', '% binario'],
    ['Asistente Ejecutivo', 50, '500 aprox.', 1, '10%'],
    ['Bronce', 50, '1.500 aprox.', 1, '11%'],
    ['Plata', 50, '2.500 aprox.', 1, '12%'],
    ['Oro', 100, 4000, 1, '13%'],
    ['Platino', 100, 8000, 2, '14%'],
    ['Diamante', 100, 12000, 2, '15%'],
    ['Diamante Ejecutivo', 100, 15000, 3, '15%'],
    ['Diamante Premier', 100, 20000, 4, '15%'],
    ['Diamante Royal', 100, 30000, 4, '15%'],
    ['Diamante Corona', 100, 40000, 4, '15%'],
    [''],
    ['ESTADOS DEL PROSPECTO'],
    ['Estado', 'Siguiente acción sugerida']
  ];
  LISTAS['Estado'].forEach(function (e) { bloques.push([e, CONSEJOS[e]]); });
  bloques.push(['']);
  bloques.push(['REGLAS CLAVE']);
  bloques.push(['Recompra mínima', '50 PV al mes para seguir activo']);
  bloques.push(['Binario', 'Paga sobre la pierna débil, en múltiplos de 100']);
  bloques.push(['Margen venta directa', 'Alrededor del 40% sugerido']);
  bloques.push(['Ingresos', 'Gano Excel no garantiza ningún nivel de ingresos']);

  const ancho = 5;
  const valores = bloques.map(function (f) { const r = f.slice(); while (r.length < ancho) r.push(''); return r; });
  sh.getRange(1, 1, valores.length, ancho).setValues(valores);
  valores.forEach(function (f, i) {
    if (f[1] === '' && f[0] && f[0] === f[0].toUpperCase()) sh.getRange(i + 1, 1).setFontWeight('bold').setFontColor('#1b5e20');
    if (['Paquete', 'Rango', 'Estado'].indexOf(f[0]) >= 0 && f[1]) sh.getRange(i + 1, 1, 1, ancho).setFontWeight('bold').setBackground('#e8f5e9');
  });
  sh.getRange('C3:C6').setNumberFormat('$#,##0');
  sh.autoResizeColumns(1, ancho);
}

/* ───────────────────────── Resumen ───────────────────────── */

function crearResumen_(ss) {
  let sh = ss.getSheetByName(HOJA_RESUMEN);
  if (!sh) sh = ss.insertSheet(HOJA_RESUMEN, 0);
  sh.clear();
  sh.getRange(1, 1, sh.getMaxRows(), sh.getMaxColumns()).clearDataValidations();
  const D = "'" + HOJA_DB + "'!";
  const r = function (n) { return D + columnaLetra_(C[n]) + '2:' + columnaLetra_(C[n]); };
  const SEMANA = '(TODAY()-WEEKDAY(TODAY(),2)+1)';
  const titulo = function (fila, texto) {
    sh.getRange(fila, 2).setValue(texto).setFontWeight('bold').setFontColor('#1b5e20').setFontSize(12);
  };
  const encabezado = function (fila, arr) {
    sh.getRange(fila, 2, 1, arr.length).setValues([arr]).setFontWeight('bold').setBackground('#1b5e20').setFontColor('#ffffff');
  };

  sh.getRange('B1').setValue('RESUMEN DE PROSPECCIÓN · GANO EXCEL').setFontWeight('bold').setFontSize(15);
  sh.getRange('B2').setValue('Hoja bloqueada: se actualiza sola desde la app. Solo el dueño puede editarla.').setFontColor('#6b6b6b');

  titulo(4, 'PARÁMETROS');
  sh.getRange('B5:D5').setValues([['Margen por caja (COP)', 40000, 'Editable por el dueño de la hoja']]);
  sh.getRange('C5').setNumberFormat('$#,##0');

  titulo(7, 'INDICADORES GENERALES');
  encabezado(8, ['Indicador', 'Valor', 'Regla']);
  const ind = [
    ['Seguimientos de hoy o atrasados', '=SUMPRODUCT((' + r('Próximo seguimiento') + '<>"")*(' + r('Próximo seguimiento') + '<=TODAY())*ISNA(MATCH(' + r('Estado') + ',{"Cliente","Socio","Rechazó","No volvió"},0)))', 'Pendientes por atender'],
    ['Total prospectos', '=COUNTA(' + r('ID') + ')', 'Todas las personas registradas'],
    ['Total contactados', '=COUNTIFS(' + r('ID') + ',"<>",' + r('Estado') + ',"<>Por contactar")', 'Estado distinto de "Por contactar"'],
    ['Clientes', '=COUNTIF(' + r('Estado') + ',"Cliente")', 'Compran producto'],
    ['Socios (compraron paquete)', '=COUNTIF(' + r('Estado') + ',"Socio")', 'Entraron al negocio'],
    ['Rechazaron', '=COUNTIF(' + r('Estado') + ',"Rechazó")', 'Dijeron que no'],
    ['No volvieron', '=COUNTIF(' + r('Estado') + ',"No volvió")', 'Dejaron de responder'],
    ['Cajas al mes (clientes)', '=SUMIF(' + r('Estado') + ',"Cliente",' + r('Cajas al mes') + ')', 'Suma de cajas de clientes'],
    ['Ganancia estimada de venta', '=C16*C5', 'Cajas × margen por caja'],
    ['Tasa de conversión', '=IFERROR((C12+C13)/C11,0)', '(Clientes + Socios) / Contactados']
  ];
  sh.getRange(9, 2, ind.length, 3).setValues(ind);
  sh.getRange('C17').setNumberFormat('$#,##0');
  sh.getRange('C18').setNumberFormat('0.0%');

  titulo(20, 'METAS DE LA SEMANA (desde el lunes)');
  encabezado(21, ['Actividad', 'Meta', 'Logrado', '% avance', 'Progreso']);
  const metas = [
    ['Nombres nuevos', 10, '=COUNTIFS(' + r('Fecha registro') + ',">="&' + SEMANA + ')'],
    ['Contactos realizados', 15, '=COUNTIFS(' + r('Último contacto') + ',">="&' + SEMANA + ')'],
    ['Muestras entregadas', 5, '=COUNTIFS(' + r('Último contacto') + ',">="&' + SEMANA + ',' + r('Estado') + ',"Muestra entregada")'],
    ['Presentaciones vistas', 2, '=COUNTIFS(' + r('Último contacto') + ',">="&' + SEMANA + ',' + r('Estado') + ',"Presentación vista")']
  ];
  metas.forEach(function (m, i) {
    const f = 22 + i;
    sh.getRange(f, 2, 1, 3).setValues([m]);
    sh.getRange(f, 5).setFormula('=IFERROR(MIN(1,D' + f + '/C' + f + '),0)').setNumberFormat('0%');
    sh.getRange(f, 6).setFormula('=SPARKLINE(E' + f + ',{"charttype","bar";"max",1;"color1","#2e7d32"})');
  });

  // Resumen por usuario
  const iniU = 28, finU = iniU + 50;
  titulo(iniU - 2, 'RESUMEN POR USUARIO');
  encabezado(iniU - 1, ['Usuario', 'Prospectos', 'Clientes', 'Socios', 'Rechazó', 'No volvió',
    'Inteligente', 'ESP1', 'ESP2', 'ESP3', 'Pierna izq.', 'Pierna der.', 'Cajas/mes']);
  sh.getRange(iniU, 2).setFormula("=IFERROR(FILTER('" + HOJA_USUARIOS + "'!A2:A,'" + HOJA_USUARIOS + "'!A2:A<>\"\"),\"\")");
  const U = 'B' + iniU + ':B' + finU;
  const mapa = function (expr) { return '=MAP(' + U + ',LAMBDA(u,IF(u="","",' + expr + ')))'; };
  const porUsuario = [
    'COUNTIF(' + r('Usuario') + ',u)',
    'COUNTIFS(' + r('Usuario') + ',u,' + r('Estado') + ',"Cliente")',
    'COUNTIFS(' + r('Usuario') + ',u,' + r('Estado') + ',"Socio")',
    'COUNTIFS(' + r('Usuario') + ',u,' + r('Estado') + ',"Rechazó")',
    'COUNTIFS(' + r('Usuario') + ',u,' + r('Estado') + ',"No volvió")',
    'COUNTIFS(' + r('Usuario') + ',u,' + r('Paquete') + ',"Inteligente")',
    'COUNTIFS(' + r('Usuario') + ',u,' + r('Paquete') + ',"ESP1")',
    'COUNTIFS(' + r('Usuario') + ',u,' + r('Paquete') + ',"ESP2")',
    'COUNTIFS(' + r('Usuario') + ',u,' + r('Paquete') + ',"ESP3")',
    'COUNTIFS(' + r('Usuario') + ',u,' + r('Estado') + ',"Socio",' + r('Pierna') + ',"Izquierda")',
    'COUNTIFS(' + r('Usuario') + ',u,' + r('Estado') + ',"Socio",' + r('Pierna') + ',"Derecha")',
    'SUMIFS(' + r('Cajas al mes') + ',' + r('Usuario') + ',u,' + r('Estado') + ',"Cliente")'
  ];
  porUsuario.forEach(function (expr, i) { sh.getRange(iniU, 3 + i).setFormula(mapa(expr)); });

  // Detalle de resultados finales
  const iniDet = finU + 3;
  titulo(iniDet - 2, 'DETALLE: SOCIOS (PAQUETE Y PIERNA), RECHAZOS Y LOS QUE NO VOLVIERON');
  encabezado(iniDet - 1, ['Usuario', 'Nombre', 'Estado', 'Paquete', 'Pierna', 'Objeción', 'Último contacto']);
  const est = r('Estado');
  sh.getRange(iniDet, 2).setFormula('=IFERROR(SORT(FILTER(CHOOSECOLS(' + D + 'A2:' + columnaLetra_(COLS.length) + ',' +
    [C['Usuario'], C['Nombre'], C['Estado'], C['Paquete'], C['Pierna'], C['Objeción'], C['Último contacto']].join(',') +
    '),(' + est + '="Socio")+(' + est + '="Rechazó")+(' + est + '="No volvió")),1,TRUE,3,TRUE),"Sin registros todavía")');
  sh.getRange(iniDet, 8, 500, 1).setNumberFormat('dd/MM/yyyy');

  sh.setColumnWidth(1, 20);
  sh.setColumnWidths(2, 1, 240);
  sh.setColumnWidths(3, 13, 105);
  sh.setFrozenRows(2);
}

/* ───────────────────────── Hojas por usuario ───────────────────────── */

function crearHojasUsuarios() {
  const ss = SpreadsheetApp.getActive();
  usuariosActivos_().forEach(function (u) { asegurarHojaUsuario_(u.usuario); });
}

function nombreHoja_(usuario) {
  let n = String(usuario).replace(/[\[\]\*\?\/\\:']/g, '').trim().substring(0, 90);
  if (HOJAS_SISTEMA.indexOf(n) >= 0) n = 'U - ' + n;
  return n;
}

function asegurarHojaUsuario_(usuario) {
  const ss = SpreadsheetApp.getActive();
  const nombre = nombreHoja_(usuario);
  let sh = ss.getSheetByName(nombre);
  if (sh) return sh;
  sh = ss.insertSheet(nombre);
  sh.getRange(1, 1, 1, COLS.length).setValues([COLS])
    .setFontWeight('bold').setBackground('#2e7d32').setFontColor('#ffffff');
  sh.setFrozenRows(1);
  const D = "'" + HOJA_DB + "'!";
  const u = String(usuario).replace(/"/g, '""');
  sh.getRange('A2').setFormula('=IFERROR(SORT(FILTER(' + D + 'A2:' + columnaLetra_(COLS.length) + ',' + D +
    columnaLetra_(C['Usuario']) + '2:' + columnaLetra_(C['Usuario']) + '="' + u + '"),' + C['Próximo seguimiento'] + ',TRUE),"Sin prospectos todavía")');
  [C['Fecha registro'], C['Último contacto'], C['Próximo seguimiento']].forEach(function (c) {
    sh.getRange(2, c, sh.getMaxRows() - 1, 1).setNumberFormat('dd/MM/yyyy');
  });
  aplicarColores_(sh);
  proteger_(sh);
  return sh;
}

function proteger_(sh) {
  if (!sh) return;
  sh.getProtections(SpreadsheetApp.ProtectionType.SHEET).forEach(function (p) { p.remove(); });
  const p = sh.protect().setDescription('Bloqueada por Gano Tracker');
  p.addEditor(Session.getEffectiveUser());
  p.removeEditors(p.getEditors());
  if (p.canDomainEdit()) p.setDomainEdit(false);
}

/* ───────────────────────── Usuarios y acceso ───────────────────────── */

function usuariosActivos_() {
  const sh = SpreadsheetApp.getActive().getSheetByName(HOJA_USUARIOS);
  if (!sh || sh.getLastRow() < 2) return [];
  return sh.getRange(2, 1, sh.getLastRow() - 1, 3).getDisplayValues()
    .filter(function (f) { return f[0].trim() && f[2].trim().toLowerCase() !== 'no'; })
    .map(function (f) { return { usuario: f[0].trim(), pin: f[1].trim() }; });
}

function validar_(auth) {
  if (!auth || !auth.usuario || !auth.pin) throw new Error('Debes iniciar sesión.');
  const buscado = String(auth.usuario).trim().toLowerCase();
  const u = usuariosActivos_().filter(function (x) {
    return x.usuario.toLowerCase() === buscado && x.pin === String(auth.pin).trim();
  })[0];
  if (!u) throw new Error('Usuario o PIN incorrecto, o usuario inactivo.');
  return u.usuario;
}

/* ───────────────────────── Funciones que usa la app ───────────────────────── */

function iniciarSesion(auth) {
  const usuario = validar_(auth);
  asegurarHojaUsuario_(usuario);
  return { usuario: usuario, listas: LISTAS, consejos: CONSEJOS };
}

function agregarProspecto(auth, d) {
  const usuario = validar_(auth);
  if (!d || !String(d.nombre || '').trim()) throw new Error('El nombre es obligatorio.');
  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const db = SpreadsheetApp.getActive().getSheetByName(HOJA_DB);
    const hoy = new Date();
    const fila = COLS.map(function () { return ''; });
    const set = function (n, v) { fila[C[n] - 1] = v; };
    set('ID', nuevoId_());
    set('Fecha registro', hoy);
    set('Usuario', usuario);                        // siempre el de la sesión, nunca del formulario
    set('Nombre', String(d.nombre).trim());
    set('WhatsApp', limpiarTel_(d.whatsapp));
    set('Ciudad/barrio', String(d.ciudad || '').trim());
    set('Notas', String(d.notas || '').trim());
    set('Cajas al mes', Number(d.cajas) || '');
    set('Próximo seguimiento', aFecha_(d.seguimiento));
    ['Origen', 'Tipo', 'Temperatura', 'Estado', 'Objeción', 'Producto', 'Paquete', 'Pierna'].forEach(function (campo) {
      set(campo, deLista_(campo, d[clave_(campo)]));
    });
    if (!fila[C['Estado'] - 1]) set('Estado', 'Contactado');
    if (fila[C['Estado'] - 1] !== 'Por contactar') set('Último contacto', hoy);
    db.appendRow(fila);
    asegurarHojaUsuario_(usuario);
    return { ok: true, consejo: CONSEJOS[fila[C['Estado'] - 1]] || '' };
  } finally {
    lock.releaseLock();
  }
}

function misProspectos(auth) {
  const usuario = validar_(auth);
  const db = SpreadsheetApp.getActive().getSheetByName(HOJA_DB);
  if (db.getLastRow() < 2) return { lista: [], izq: 0, der: 0 };
  const datos = db.getRange(2, 1, db.getLastRow() - 1, COLS.length).getValues();
  let izq = 0, der = 0;
  const lista = [];
  datos.forEach(function (f) {
    if (f[C['Usuario'] - 1] !== usuario) return;
    const o = {};
    COLS.forEach(function (n, i) { o[clave_(n)] = f[i] instanceof Date ? Utilities.formatDate(f[i], TZ, 'yyyy-MM-dd') : f[i]; });
    if (o.estado === 'Socio' && o.pierna === 'Izquierda') izq++;
    if (o.estado === 'Socio' && o.pierna === 'Derecha') der++;
    lista.push(o);
  });
  return { lista: lista, izq: izq, der: der, hoy: Utilities.formatDate(new Date(), TZ, 'yyyy-MM-dd') };
}

function actualizarProspecto(auth, id, cambios) {
  const usuario = validar_(auth);
  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const db = SpreadsheetApp.getActive().getSheetByName(HOJA_DB);
    const celda = db.getRange(2, C['ID'], Math.max(db.getLastRow() - 1, 1), 1)
      .createTextFinder(String(id)).matchEntireCell(true).findNext();
    if (!celda) throw new Error('No se encontró el prospecto.');
    const fila = celda.getRow();
    const rango = db.getRange(fila, 1, 1, COLS.length);
    const v = rango.getValues()[0];
    if (v[C['Usuario'] - 1] !== usuario) throw new Error('Este prospecto no es tuyo.');
    const set = function (n, val) { v[C[n] - 1] = val; };
    ['Tipo', 'Temperatura', 'Estado', 'Objeción', 'Producto', 'Paquete', 'Pierna'].forEach(function (campo) {
      const k = clave_(campo);
      if (cambios[k] !== undefined) set(campo, deLista_(campo, cambios[k]));
    });
    if (cambios.cajas !== undefined) set('Cajas al mes', Number(cambios.cajas) || '');
    if (cambios.seguimiento !== undefined) set('Próximo seguimiento', aFecha_(cambios.seguimiento));
    if (cambios.whatsapp) set('WhatsApp', limpiarTel_(cambios.whatsapp));
    if (cambios.nota && String(cambios.nota).trim()) {
      const previa = String(v[C['Notas'] - 1] || '');
      set('Notas', (previa ? previa + '\n' : '') + Utilities.formatDate(new Date(), TZ, 'dd/MM') + ': ' + String(cambios.nota).trim());
    }
    set('Último contacto', new Date());
    v[C['Usuario'] - 1] = usuario;                     // el usuario nunca cambia
    rango.setValues([v]);
    return { ok: true, consejo: CONSEJOS[v[C['Estado'] - 1]] || '' };
  } finally {
    lock.releaseLock();
  }
}

/* ───────────────────────── Utilidades ───────────────────────── */

function clave_(campo) {
  return {
    'ID': 'id', 'Fecha registro': 'registro', 'Usuario': 'usuario', 'Nombre': 'nombre', 'WhatsApp': 'whatsapp',
    'Ciudad/barrio': 'ciudad', 'Origen': 'origen', 'Tipo': 'tipo', 'Temperatura': 'temperatura', 'Estado': 'estado',
    'Último contacto': 'ultimo', 'Próximo seguimiento': 'seguimiento', 'Objeción': 'objecion', 'Producto': 'producto',
    'Cajas al mes': 'cajas', 'Paquete': 'paquete', 'Pierna': 'pierna', 'Notas': 'notas'
  }[campo];
}

function deLista_(campo, valor) {
  return LISTAS[campo].indexOf(valor) >= 0 ? valor : '';
}

function aFecha_(s) {
  if (!s) return '';
  const m = String(s).match(/^(\d{4})-(\d{2})-(\d{2})$/);
  return m ? new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]), 12) : '';
}

function limpiarTel_(t) {
  return String(t || '').replace(/[^\d+]/g, '');
}

function nuevoId_() {
  return 'P' + Utilities.formatDate(new Date(), TZ, 'yyMMddHHmmss') + Math.floor(Math.random() * 90 + 10);
}

function columnaLetra_(n) {
  let s = '';
  while (n > 0) { const m = (n - 1) % 26; s = String.fromCharCode(65 + m) + s; n = Math.floor((n - 1) / 26); }
  return s;
}
