# Prueba de aceptación · B-28 Generar y exportar reportes REP-001 a REP-014

| Campo | Valor |
| --- | --- |
| Historia | B-28 (SCRUM-237) · subtarea B-28.3 (SCRUM-486) · Sprint 4 · Could · Low · 5 SP |
| Requisitos | RF-091, RF-092, UI-021, RNF-012, VAL-015, ADR-0007, DEC-242 a DEC-245 |
| Pantallas | B-06 (`/app/administracion/reportes`) |
| Versión probada | `develop` en `b874cd4` (incluye B-28.1 #217 y B-28.2 #231), contra el proyecto compartido de Supabase |
| Fecha | 2026-11-30 |
| Ejecutó | Leonardo, con un agente de IA (Claude) que manejó el navegador; Leonardo inició cada sesión |
| Resultado global | **Aprobado con un defecto menor** (5 de 5 criterios; D-1 no bloquea) |

Terminado cuando (Jira, SCRUM-486): evidencia de **una muestra** de reportes con sus filtros,
exportados, y del ámbito de un usuario de club. La muestra cubre un reporte de cada grupo de la
pantalla (Competencia, Disciplina, Arbitraje y Administración); los catorce reportes ya están
cubiertos uno por uno en `ReportesIT`, y además se consultaron los trece por la API (CA-5).

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | Proyecto compartido de Supabase (PostgreSQL 17.11), con las migraciones de `develop` en `b874cd4` |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080`, en la computadora de Leonardo |
| Frontend | `npm run dev` en `http://localhost:5173` (proxy hacia el backend) |
| Navegador | Google Chrome en Windows, ventana de 1366 × 900 (área visible 1350 × 715) y 500 px de ancho para la vista angosta |

Para tener dos sesiones a la vez sin cerrar la del Administrador se usaron dos orígenes del mismo
frontend: `http://localhost:5173` (Administrador) y `http://[::1]:5173` (Directiva, luego Tesorero y
luego Capturista), que guardan su sesión por separado. Las capturas de escritorio se tomaron con el
zoom de la página al 67 % para que quepa la tabla completa.

## 2. Cuentas y datos de prueba

Las cuentas se identifican por su rol; sus correos y contraseñas no se publican en el repositorio.

| Cuenta | Rol y ámbito | Permisos relevantes |
| --- | --- | --- |
| **Administrador** | `ADMINISTRADOR_GENERAL` · LIGA | `reportes.reporte:CONSULTAR`, `reportes.reporte:EXPORTAR` y `auditoria.registro:CONSULTAR` |
| **Tesorero** | `TESORERO` · LIGA | `reportes.reporte:CONSULTAR` y `EXPORTAR`; **sin** `auditoria.registro:CONSULTAR` |
| **Directiva** | `DIRECTIVA_CLUB` · CLUB Real Patzcuaro | `reportes.reporte:CONSULTAR` y `EXPORTAR` en el ámbito de su club |
| **Capturista** | `CAPTURISTA` · LIGA | Sin `reportes.reporte:CONSULTAR` ni `EXPORTAR` |

Datos del compartido (ficticios, de pruebas anteriores; no se creó nada para esta prueba):

| Dato | Valor en la base al ejecutar |
| --- | --- |
| Partidos | 8: 3 solo entre equipos de CamiloSextos, 1 solo de Real Patzcuaro y 4 entre equipos de los dos clubes |
| Cobros | 22: CamiloSextos 14 `PENDIENTE`; Real Patzcuaro 5 `PENDIENTE` y 3 `VENCIDO` |
| Sanciones y castigados | Ninguno (REP-004 y REP-005 se revisan solo por sus columnas) |
| Resultados oficiales | Ninguno (REP-003 sale con todos los equipos en cero) |

## 3. Escenarios

### CA-1 · Consultar un reporte con filtros (RF-091) — **Aprobado**

**Pasos**

1. Entrar como **Administrador** y abrir *Administración → Reportes*.
2. Elegir **REP-001 Programación**; aplicar *Desde* 01/12/2026, *Hasta* 07/12/2026 y *Cancha* «Cancha Real Pátzcuaro · Demostración».
3. Recargar el navegador.
4. Elegir **REP-003 Tabla de posiciones** con *Temporada 2026–2027*, y **REP-012 Adeudos y pagos** con *Estado = Pendiente*.
5. Repetir el paso 2 con la ventana al ancho mínimo de Chrome (500 px).

**Resultado esperado**

- La vista previa muestra las columnas del contrato (§6.12) y solo filas que cumplen los filtros.
- El reporte y los filtros quedan en la URL y sobreviven a la recarga.
- En una ventana angosta la tabla se desplaza sin romper la página.

**Resultado obtenido**

- REP-001 filtrado: **3 filas**, las tres del 5 dic en esa cancha, las mismas que da la base de datos para ese rango y cancha.
- La URL queda como `?reporte=programacion&desde=2026-12-01&hasta=2026-12-07&canchaId=…`; tras recargar, los cuatro controles conservan sus valores y la tabla vuelve con 3 filas.
- REP-003: 7 equipos de la temporada con PJ a Pts. en 0, porque no hay resultados oficiales todavía.
- REP-012: 22 cobros sin filtro y **19** con *Pendiente* (14 + 5, igual que la base).
- A 500 px los filtros se apilan y la tabla se desplaza en horizontal dentro de su recuadro; la página no se desborda (`scrollWidth` 485 px). Chrome no permite una ventana más angosta, así que no se probó a 360 px.

**Evidencia** · [`CA1-programacion-filtros.png`](evidencias/B-28/CA1-programacion-filtros.png), [`CA1-tabla.png`](evidencias/B-28/CA1-tabla.png), [`CA1-adeudos-pendientes.png`](evidencias/B-28/CA1-adeudos-pendientes.png), [`CA1-500px.png`](evidencias/B-28/CA1-500px.png)

**Pruebas automáticas relacionadas** · `ReportesIT.programacion`, `tabla`, `adeudos`; `PantallaReportes.test.tsx` («los filtros aplicados viajan a la API y vuelven a la primera página»)

### CA-2 · Exportar a Excel y a PDF con los filtros aplicados (RF-092, DEC-242, DEC-245) — **Aprobado con defecto menor D-1**

**Pasos**

1. Con **REP-012** filtrado por *Estado = Pendiente*, pulsar **Descargar Excel** y luego **Descargar PDF**.
2. Abrir los dos archivos. Los archivos se leyeron dentro del navegador en el momento de la descarga, sin copiarlos al repositorio.
3. Exportar **REP-003** a Excel para comparar cómo se guardan los números enteros.

**Resultado esperado**

- Los archivos se llaman `REP-012_AAAA-MM-DD.xlsx` y `REP-012_AAAA-MM-DD.pdf`.
- Traen título, filtros aplicados, fecha de generación y **todas** las filas filtradas.
- En Excel los números quedan como números (DEC-242); en el PDF el encabezado de la tabla se repite en cada página.

**Resultado obtenido**

- `REP-012_2026-11-30.xlsx` (5,092 bytes) y `REP-012_2026-11-30.pdf` (3,776 bytes), con el tipo MIME correcto.
- Excel: fila 1 con «REP-012 · Adeudos y pagos», fila 2 con «Generado el 30/11/2026 20:54 · 19 filas · Filtros: estado = PENDIENTE», encabezados y **19 filas**, todas `PENDIENTE`.
- PDF: 2 páginas con las 19 filas; el encabezado de la tabla se repite en la página 2.
- **Defecto D-1:** en el Excel de REP-012 la columna *Monto* se guarda como **texto** (`t="s"`, «200.00»), no como número. En REP-003 los enteros (Pos., PJ… Pts.) sí se guardan como número (`t="n"`).

**Evidencia** · [`CA2-excel-contenido.txt`](evidencias/B-28/CA2-excel-contenido.txt), [`CA2-pdf-pagina1.png`](evidencias/B-28/CA2-pdf-pagina1.png), [`CA2-pdf-pagina2.png`](evidencias/B-28/CA2-pdf-pagina2.png)

**Pruebas automáticas relacionadas** · `ReportesIT.exportar`; `ReporteControllerTest` («con Accept de Excel exporta un .xlsx como adjunto»); `PantallaReportes.test.tsx` («exporta con los filtros aplicados, sin paginación…»)

### CA-3 · Ámbito de un usuario de club (DEC-244, ADR-0007) — **Aprobado**

**Pasos**

1. Como **Administrador**, consultar **REP-001** y **REP-012** sin filtros.
2. Como **Directiva** de Real Patzcuaro, consultar los mismos reportes sin filtros.
3. Como Directiva, abrir REP-012 con `clubId` de CamiloSextos en la URL (la lista de clubes de su pantalla solo ofrece Real Patzcuaro).
4. Exportar REP-001 a Excel como Directiva.

**Resultado esperado**

- La Directiva solo ve partidos donde juega un equipo de su club y cobros de su club.
- Un filtro por un club ajeno no muestra nada: el ámbito va en el `WHERE`.
- La exportación respeta el mismo ámbito.

**Resultado obtenido**

| Reporte | Administrador | Directiva Real Patzcuaro |
| --- | --- | --- |
| REP-001 | 8 partidos | **5**: no aparecen los 3 que son solo entre equipos de CamiloSextos |
| REP-012 | 22 cobros | **8**, todos de Real Patzcuaro (5 pendientes y 3 vencidos) |
| REP-012 con club CamiloSextos | — | **0 filas** («Ninguna fila coincide con los filtros») y botones de descarga deshabilitados |
| Excel de REP-001 | — | `REP-001_2026-11-30.xlsx` con las mismas **5** filas |

**Evidencia** · [`CA3-admin-programacion.png`](evidencias/B-28/CA3-admin-programacion.png), [`CA3-directiva-programacion.png`](evidencias/B-28/CA3-directiva-programacion.png), [`CA3-directiva-adeudos.png`](evidencias/B-28/CA3-directiva-adeudos.png), [`CA3-directiva-adeudos-club-ajeno.png`](evidencias/B-28/CA3-directiva-adeudos-club-ajeno.png), [`CA2-excel-contenido.txt`](evidencias/B-28/CA2-excel-contenido.txt) (sección «Exportación con ámbito de club»)

**Pruebas automáticas relacionadas** · `ReportesIT.programacion` («la Directiva de un club ajeno no ve el partido»), `ReportesIT.tabla`, `ReportesIT.arbitros`, `ReportesIT.exportar`

### CA-4 · Permisos: auditoría y cuentas sin permiso (VAL-015, DEC-244) — **Aprobado**

**Pasos**

1. Como **Administrador**, confirmar que la lista incluye **REP-010 Auditoría** y consultarlo.
2. Como **Tesorero** y como **Directiva**, revisar la lista de reportes, abrir `?reporte=auditoria` por URL y llamar a la API.
3. Como **Capturista**, revisar el menú, abrir `/app/administracion/reportes` por URL y llamar a la API.

**Resultado esperado**

- REP-010 se consulta con el Administrador y no muestra el `detalle` del registro.
- Quien no tiene `auditoria.registro:CONSULTAR` no ve REP-010 y la API le responde 403.
- Quien no tiene `reportes.reporte:CONSULTAR` no tiene la opción ni puede consultar.

**Resultado obtenido**

- Administrador: REP-010 con 317 registros y las columnas Fecha, Usuario, Módulo, Operación, Entidad, Registro y Motivo; **sin `detalle`**.
- Tesorero: la lista tiene 12 reportes y **no** incluye REP-010. Por URL, la pantalla muestra «No tienes permiso para consultar esto». La API responde `403 VAL-015`. En REP-012 ve los 22 cobros de toda la liga.
- Directiva: la lista tampoco incluye REP-010 y la API responde `403 VAL-015`.
- Capturista: el menú solo tiene *Inicio* y *Partidos*, y la ruta muestra «Error 403 · No tienes permiso para esta acción». La API responde `403 VAL-015` en la vista y `403` en la exportación a PDF.
- La captura de la lista del Tesorero se tomó mostrando el `<select>` desplegado como lista (`size`), porque Chrome no incluye en la captura la lista nativa abierta.

**Evidencia** · [`CA4-admin-auditoria.png`](evidencias/B-28/CA4-admin-auditoria.png), [`CA4-tesorero-sin-rep010.png`](evidencias/B-28/CA4-tesorero-sin-rep010.png), [`CA4-tesorero-rep010-por-url.png`](evidencias/B-28/CA4-tesorero-rep010-por-url.png), [`CA4-capturista-sin-permiso.png`](evidencias/B-28/CA4-capturista-sin-permiso.png), [`CA5-api-validaciones.txt`](evidencias/B-28/CA5-api-validaciones.txt)

**Pruebas automáticas relacionadas** · `ReportesIT.auditoria`, `ReportesIT.sinPermiso`; `PantallaReportes.test.tsx` (VAL-015 y «REP-010 solo aparece con el permiso de auditoría»)

### CA-5 · Filtros inválidos y datos personales (DEC-243, RNF-012) — **Aprobado**

**Pasos**

1. En REP-001 poner *Desde* 07/12/2026 y *Hasta* 01/12/2026 y aplicar.
2. Llamar a la API con un reporte inexistente, un filtro que el reporte no acepta, `desde` posterior a `hasta` y una fecha mal formada.
3. Consultar los 13 reportes por la API y revisar columnas y valores; ver REP-007, que lleva nombres de personas.

**Resultado esperado**

- El campo explica el error y no se consulta.
- La API responde `404` o `400 VALIDACION` en el orden de DEC-243.
- Ningún reporte muestra ni exporta CURP, fecha de nacimiento, correo ni teléfono.

**Resultado obtenido**

- Pantalla: el campo *Hasta* se marca con «“Hasta” no puede ser anterior a “Desde”. Corrige una de las dos fechas.». La URL no cambia y la tabla anterior no se vuelve a pedir.
- API:
  - reporte inexistente: `404 NO_ENCONTRADO`;
  - `grupoId` en REP-001: `400 VALIDACION`, «no acepta el filtro «grupoId». Acepta: desde, hasta, categoriaId, canchaId»;
  - fechas invertidas: `400 VALIDACION`;
  - `07-12-2026`: `400 VALIDACION`, «formato válido (AAAA-MM-DD)».
- Los 13 reportes responden 200. Ninguna columna se llama curp, correo, email, teléfono o nacimiento, y ningún valor tiene forma de CURP o de correo. REP-007 muestra el nombre del jugador, su equipo, club, cambio y motivo, sin otros datos personales.

**Evidencia** · [`CA5-hasta-antes-de-desde.png`](evidencias/B-28/CA5-hasta-antes-de-desde.png), [`CA5-historial-sin-datos-personales.png`](evidencias/B-28/CA5-historial-sin-datos-personales.png), [`CA5-api-validaciones.txt`](evidencias/B-28/CA5-api-validaciones.txt)

**Pruebas automáticas relacionadas** · `ReportesIT.errores`, `ReportesIT.castigados` («sin CURP»); `PantallaReportes.test.tsx` («“Hasta” anterior a “Desde”…»)

## 4. Defectos encontrados

| ID | Severidad | Descripción | Dónde |
| --- | --- | --- | --- |
| D-1 | Menor | En la exportación a Excel, las columnas decimales (*Monto* de REP-012) se guardan como texto («200.00», celda `t="s"`) en lugar de número, contra DEC-242 («los números quedan como números en Excel»). No se pueden sumar ni filtrar como importes en Excel. Los enteros sí salen como número. `ExportadorReportes.excel` manda a `hoja.value(…, Number)` todo lo que es `Number`, así que hay que revisar cómo llega `cobros.monto` (`numeric`) a la fila o cómo FastExcel 0.18.4 escribe un `BigDecimal`. `ReportesIT.exportar` no revisa el tipo de las celdas. | B-28.1 (backend) |

### Verificación de DEF-12 (4 de diciembre de 2026)

- **D-1 — no se reproduce en `develop`; se deja la aserción que faltaba.** `ReportesIT.exportarNumeros`
  exporta REP-012 con un cobro de prueba y lee la celda `E5` (*Monto*): es `t="n"` con `350.00`; en
  REP-003 la celda `M5` (*Pts.*) es `t="n"` con `0`. `ReporteRepository.listar` entrega `monto` como
  `java.math.BigDecimal` y `ExportadorReportes.excel` lo manda a la celda numérica de FastExcel 0.18.4,
  que la escribe como número (comprobado con PostgreSQL 17 en Testcontainers y con las migraciones del
  repositorio). El archivo de la prueba original se generó con un backend que ya no corresponde a
  `develop`; la aserción del tipo de celda evita que el defecto pase inadvertido si vuelve a ocurrir.
- **O-1 — corregido.** Sin `canchas.cancha:CONSULTAR`, los filtros de REP-001 y REP-009 ya no ofrecen
  *Cancha* ni muestran el aviso de error; el reporte funciona con los demás filtros. Prueba:
  `PantallaReportes.test.tsx`, «DEF-12 O-1».
- **O-2 — corregido.** Un reporte de la URL que la cuenta no puede consultar no se toma como elegido:
  el selector queda en «Elige un reporte», no se muestran sus filtros, no se consulta la API y se
  explica «No tienes permiso para consultar este reporte». Prueba: `PantallaReportes.test.tsx`,
  «DEF-12 O-2».

Pruebas automáticas: `ReportesIT.exportarNumeros` (backend) y `PantallaReportes.test.tsx`
«DEF-12 O-1» y «DEF-12 O-2» (frontend).

## 5. Observaciones (no bloquean)

- **O-1.** *(Corregida en DEF-12.)* Con la Directiva, el filtro *Cancha* de REP-001 (que REP-009 también usa) decía «No se pudo cargar la lista; el filtro no está disponible», porque el rol no tiene `canchas.cancha:CONSULTAR`. Ahora el filtro no se muestra; el reporte funciona sin él.
- **O-2.** *(Corregida en DEF-12.)* Si se abre por URL un reporte que la cuenta no puede consultar (Tesorero con `?reporte=auditoria`), el selector decía «REP-001 · Programación» mientras la descripción y los filtros eran los de Auditoría. Ahora el selector queda en «Elige un reporte», sin los filtros de Auditoría, y se explica que no hay permiso.
- **O-3.** El compartido no tiene sanciones, castigados ni resultados oficiales, así que REP-004 y REP-005 se revisaron solo por sus columnas y REP-003 sale en cero. El cálculo con datos está cubierto por `ReportesIT`.

## 6. Conclusión

B-28 cumple el «Terminado cuando» de SCRUM-486:
- Se consultaron con filtros reportes de los cuatro grupos de la pantalla.
- Se exportaron a Excel y PDF con los filtros aplicados y todas las filas.
- El ámbito de club se respeta en la vista, en la exportación y ante un filtro por un club ajeno.
- Los permisos y las validaciones responden como dicen DEC-243 a DEC-245.

Queda un defecto menor, **D-1** (decimales como texto en Excel). No impide cerrar la historia, pero conviene corregirlo con un `fix(m12)` y una aserción del tipo de celda en `ReportesIT.exportar`.
