# Prueba de aceptación · B-26 Ampliar el portal: calendario, comunicados, sanciones y equipos

| Campo | Valor |
| --- | --- |
| Historia | B-26 (SCRUM-235) · subtarea B-26.3 (SCRUM-458) |
| Requisitos | RF-085, RF-086, RF-087, RF-088, RF-056, VAL-014, RNF-012, DEC-276 a DEC-279 |
| Pantallas | Portal público: `/calendario`, `/comunicados`, `/sanciones` y `/equipos` |
| API | `GET /api/v1/publico/calendario`, `/publico/comunicados`, `/publico/sanciones` y `/publico/equipos` (B-26.1) |
| Versión probada | `develop` en `573c202` (incluye B-26.1 #246 y B-26.2), con las migraciones hasta `20261203090000` |
| Fecha | 2026-12-03 (01:52 a 01:56, hora de Morelia) |
| Ejecutó | Un agente de IA (Claude), a petición de Israel; manejó el navegador y la API con cuentas locales de prueba |
| Resultado global | **Aprobado**: 4 de 4 criterios (CA-1 a CA-4) y las 2 verificaciones (V-1 y V-2). Sin defectos |

**Terminado cuando (SCRUM-458):** evidencia de que solo aparece lo publicado, sin sesión y a 360 px. → CA-1 a
CA-4 (cada sección muestra solo lo publicado, con lo no publicado creado a propósito al lado) y V-1 (sin sesión,
360 px, sin desbordes).

Criterios de B-26:

1. El calendario muestra solo las jornadas publicadas (RF-085). → **CA-1**
2. Los comunicados, solo los aprobados (RF-086). → **CA-2**
3. Las sanciones, solo las vigentes cuya difusión se autorizó (RF-087). → **CA-3**
4. El directorio de equipos, sin datos personales (RF-088, RNF-012). → **CA-4**

## 1. Entorno

Igual que la [prueba H-28.3](H-28-correccion-resultado.md#1-entorno), en la misma sesión: PostgreSQL local en
Docker (`siglim-b173`) con todas las migraciones de `develop`, servidor local que imita Supabase Auth y backend y
frontend de esta rama.

- **El portal se abre sin sesión**: en `http://[::1]:5173`, un origen distinto al de las sesiones internas
  (`localhost:5173`); `localStorage` vacío y el encabezado con «Iniciar sesión».
- **Viewport de 360 × 780 px** en el panel de navegador de la app de escritorio de Claude. En las cuatro
  páginas, `document.documentElement.scrollWidth` = 360: no hay desplazamiento horizontal.
- Las llamadas a `/publico/*` se hacen con `curl` **sin** `Authorization`.

**Por qué no el compartido.** Aprobar un comunicado y autorizar la difusión de una sanción los publica en el
portal real, y las dos acciones quedan en la auditoría. **El proyecto compartido no se tocó.**

Respuestas en [`respuestas-api.txt`](evidencias/B-26/respuestas-api.txt) y lecturas de la base en
[`base-de-datos.txt`](evidencias/B-26/base-de-datos.txt).

## 2. Datos de prueba

Lo no publicado se creó a propósito con la API, con las cuentas locales de prueba:

| Sección | Publicado | No publicado (no debe aparecer) |
| --- | --- | --- |
| Calendario (grupo A) | Jornadas 1 y 2 | **Jornada 3** en `BORRADOR` (la registró el Programador) |
| Comunicados | «Inicio de la jornada 3 de la Temporada prueba B-17» (redactó el Secretario, aprobó el Presidente) | «Cambio de horario de la jornada 3 (borrador)» en `BORRADOR` y «Comunicado en revisión (prueba B-26.3)» en `REVISION` |
| Sanciones | Pérdida de partido a Halcones (EXP-2026-0101), difusión autorizada por la Comisión | La misma sanción **antes** de autorizar su difusión |
| Equipos | Halcones, Lobos, Pumas y Toros (temporada activa) | — (ver V-2) |

## 3. Escenarios

### E-0 · Antes de publicar — **Aprobado**

**Obtenido.** Sin sesión: `GET /publico/comunicados` → `200` con `totalElementos: 0`; `GET /publico/sanciones`
→ `200 []`; `GET /publico/calendario` sin `grupoId` → `400 VALIDACION` «Indica el grupo del calendario.»; con el
grupo, las jornadas 1 y 2.

### CA-1 · El calendario solo muestra jornadas publicadas (RF-085) — **Aprobado**

**Obtenido.** Con la jornada 3 ya en `BORRADOR`, `GET /publico/calendario?grupoId=d1744000-…` → `200`
(`Cache-Control: max-age=60, public`) con las jornadas **1 y 2**, cada partido con hora, cancha, equipos,
estado y marcador (P1 con «Por default»). La página `/calendario` a 360 px muestra «Jornada 1» y «Jornada 2» y
ninguna «Jornada 3».

**Evidencia** · [`CA1-calendario-360.png`](evidencias/B-26/CA1-calendario-360.png) ·
[`respuestas-api.txt`](evidencias/B-26/respuestas-api.txt) §despues calendario.

### CA-2 · Solo los comunicados aprobados (RF-086) — **Aprobado**

**Obtenido.** Con los tres comunicados en `BORRADOR`, `REVISION` y `PUBLICADO`, `GET /publico/comunicados`
trae **uno**: «Inicio de la jornada 3 de la Temporada prueba B-17». La página `/comunicados` muestra solo esa
tarjeta, con «Leer comunicado» y el aviso «Solo se publican comunicados aprobados»; el texto de la página no
contiene los títulos del borrador ni del que está en revisión.

**Evidencia** · [`CA2-comunicados-360.png`](evidencias/B-26/CA2-comunicados-360.png) ·
[`respuestas-api.txt`](evidencias/B-26/respuestas-api.txt) §E-0 y §despues comunicados.

### CA-3 · Solo las sanciones cuya difusión se autorizó (RF-087) — **Aprobado**

**Pasos.** El Programador intenta `POST /sanciones/530d8e46-…/publicacion`; luego la Comisión la publica;
`GET /publico/sanciones` y la página `/sanciones`.

**Obtenido.** Programador → `403 VAL-015`. Comisión → `200` con `publicadaEn`, y la auditoría registra
`PUBLICAR_SANCION` (M-09). Antes de publicarla el portal devolvía `[]`; después, la pérdida de partido de
Halcones (sujeto `EQUIPO`, artículo DEMO-4, vigente desde el 3 dic 2026). La tarjeta no trae folio, montos ni
datos personales.

**Evidencia** · [`CA3-sanciones-360.png`](evidencias/B-26/CA3-sanciones-360.png) ·
[`respuestas-api.txt`](evidencias/B-26/respuestas-api.txt) §sancion sin permiso, §publicar sancion y §despues
sanciones.

### CA-4 · Directorio de equipos sin datos personales (RF-088, RNF-012) — **Aprobado**

**Obtenido.** `GET /publico/equipos` → los cuatro equipos con su club, categoría y grupo. La página `/equipos`
los agrupa en «Libre (prueba B-17) · Grupo A · 4 equipos» con la nota «El directorio es de consulta. No publica
directivos, jugadores ni datos de contacto de los clubes.». Ninguna respuesta de las cuatro trae CURP, fecha de
nacimiento, correo ni teléfono (búsqueda en `respuestas-api.txt`: 0 coincidencias).

**Evidencia** · [`CA4-equipos-360.png`](evidencias/B-26/CA4-equipos-360.png) ·
[`respuestas-api.txt`](evidencias/B-26/respuestas-api.txt) §despues equipos.

### V-1 · Sin sesión y a 360 px — **Aprobado**

**Obtenido.** Las cuatro páginas cargan en `http://[::1]:5173` sin sesión (encabezado con «Iniciar sesión»,
`localStorage` vacío) y los cuatro endpoints responden `200` sin `Authorization`. A 360 px el ancho del documento
es 360 en las cuatro: sin desplazamiento horizontal ni texto cortado en las capturas.

### V-2 · Equipos de una temporada en configuración — **Cubierto por pruebas automáticas**

No se creó una temporada en `CONFIGURACION` en esta corrida. La vista `v_publica_equipos` filtra
`t.estado <> 'CONFIGURACION'` y lo comprueba `PortalCalendarioSancionesIT` («RF-088 · DEC-279: los equipos del
grupo con su club, sin la BAJA; un grupo en CONFIGURACION no trae ninguno»).

## 4. Pruebas automáticas relacionadas

`PortalCalendarioSancionesIT` («RF-085 · DEC-276: el calendario solo trae jornadas PUBLICADO…», «RF-086 ·
DEC-277: solo los comunicados PUBLICADO…», «RF-087 · DEC-278: solo sanciones VIGENTE y publicadas…», «RF-088 ·
DEC-279: …», «RNF-012: ninguna respuesta de B-26.1 trae CURP, nombre de la persona, folio ni montos»),
`PortalControllerTest` y las de las páginas de B-26.2: `PortalCalendario.test.tsx`,
`PortalComunicados.test.tsx`, `PortalSanciones.test.tsx` y `PortalEquipos.test.tsx`.

## 5. Observaciones

- La cuenta «Comisión de prueba» tiene en la base local los roles Comisión de Arbitraje y Comisión
  Disciplinaria; el permiso para autorizar la difusión viene del segundo.
