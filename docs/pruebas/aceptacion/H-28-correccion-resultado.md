# Prueba de aceptación · H-28 Corregir un resultado oficial por resolución conservando la versión anterior

| Campo | Valor |
| --- | --- |
| Historia | H-28 (SCRUM-206) · subtarea H-28.3 (SCRUM-353) · Sprint 4 |
| Requisitos | RF-052, RN-022, RN-024, VAL-010, VAL-015, RF-093, RNF-012, DEC-249, DEC-274, DEC-290 |
| Pantallas | F-29 interna (`/app/partidos/tabla`, pestañas «Equipos» e «Histórico por jornada») y F-03 del portal (`/resultados`) |
| API | `POST` y `GET /api/v1/partidos/{id}/resultados`, `GET /api/v1/grupos/{id}/tabla`, `GET /api/v1/jornadas/{id}/tabla` y `GET /api/v1/publico/resultados` |
| Versión probada | `develop` en `573c202` (incluye H-28.1 #257 y B-25.2 #259), con las migraciones hasta `20261203090000` |
| Fecha | 2026-12-03 (01:45 a 01:55, hora de Morelia) |
| Ejecutó | Un agente de IA (Claude), a petición de Israel; manejó el navegador y la API con cuentas locales de prueba |
| Resultado global | **Aprobado**: 4 de 4 criterios (CA-1 a CA-4) y las 3 verificaciones (V-1 a V-3). Sin defectos |

**Terminado cuando (SCRUM-353):** evidencia con la tabla. → CA-3: la tabla vigente de F-29 antes y después de
la corrección, y la foto de la jornada que no cambia.

Criterios de aceptación de H-28 ([plan de sprints](../../planning/sprint-plan.md)):

1. Dada una resolución que corrige el resultado, cuando se aplica, entonces existe una versión nueva vigente y
   la anterior se conserva (RF-052, RN-024). → **CA-1** y **CA-2**
2. Sin resolución, la corrección se rechaza con `403 VAL-010`. → **V-1**
3. La tabla refleja el resultado vigente (RN-022). → **CA-3**
4. El portal (F-03) marca el resultado como corregido. → **CA-4**

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | **Local y efímera**: PostgreSQL en Docker (contenedor `siglim-b173`, puerto 6543) con `supabase/pruebas/mock_supabase.sql`, todas las migraciones de `develop` y la semilla de las pruebas B-17.3 y H-28.2 (temporada «Temporada prueba B-17», un grupo de cuatro equipos y dos expedientes resueltos) |
| Autenticación | Servidor local que imita Supabase Auth (`localhost:9999`), con cuentas de prueba que solo existen en esa base |
| Backend | `./mvnw spring-boot:run` de esta rama en `http://localhost:8080`, con `DB_URL`, `SUPABASE_URL` y `SIGLIM_LIGA_ID` apuntando a lo local |
| Frontend | `npm run dev` de esta rama en Vite (`localhost:5173`) |
| Navegador | Panel de navegador de la app de escritorio de Claude: sesión del Presidente en `http://localhost:5173` (1280 px) y portal **sin sesión** en `http://[::1]:5173` (360 px; origen distinto, sin nada en `localStorage`) |

**Por qué no el compartido.** Una corrección no se puede deshacer: la versión anterior se conserva para siempre
(RN-024) y `CORREGIR_RESULTADO` queda en la auditoría, que no se borra. Corregir a propósito un resultado del
proyecto compartido dejaría una versión 2 falsa en un partido que se usará en la demo. **El proyecto
compartido no se tocó.**

**Cómo se documentan las llamadas.** Con `curl` y el token de la cuenta que corresponde; las respuestas
completas están en [`respuestas-api.txt`](evidencias/H-28/respuestas-api.txt) y las lecturas de la base en
[`base-de-datos.txt`](evidencias/H-28/base-de-datos.txt). Los identificadores largos se abrevian
(`d174b003-…`).

## 2. Cuentas y datos de prueba

| Cuenta | Rol y ámbito | Permisos relevantes |
| --- | --- | --- |
| **Comisión** («Comisión de prueba») | Comisión Disciplinaria · Liga | `disciplina.expediente:RESOLVER` (corrige el resultado) |
| **Programador** («Programador de prueba») | Programador de partidos · Liga | `partidos.partido:CONSULTAR`; **sin** `disciplina.expediente:RESOLVER` |
| **Presidente** («Presidente de prueba») | Presidente del Comité Ejecutivo · Liga | `partidos.partido:CONSULTAR` (consulta la tabla y las versiones) |

Grupo A de «Libre (prueba B-17)»: Halcones, Toros, Pumas y Lobos. Jornadas 1 y 2 publicadas y cerradas (sus
fotos se guardaron en la prueba B-16.3, justo antes). Partido corregido: **P3, jornada 2, Halcones 1-0 Pumas**
(versión 1, de la cédula). Expedientes de la temporada:

| Expediente | Estado | Resolución |
| --- | --- | --- |
| EXP-2026-0101 | `RESUELTO` | Con sanción: pérdida de partido a Halcones (artículo DEMO-4, alineación indebida) |
| EXP-2026-0102 | `RESUELTO` | **Sin sanción** |

**Tabla esperada, calculada a mano.** Antes: los cuatro equipos con 3 puntos en dos partidos, ordenados por
diferencia de goles: Toros (+2), Pumas (+1), Lobos (−1), Halcones (−2). Después de corregir P3 a 0-3 por
default: **Pumas 6** (PJ 2, GF 5, GC 0, +5), Toros 3 (+2), Lobos 3 (−1), **Halcones 0** (GF 0, GC 6, −6).

## 3. Escenarios

Se ejecutan en este orden: los rechazos (V-1 a V-3) antes de la corrección válida, para comprobar que no crean
versiones.

### V-1 · Sin una resolución que la ordene, la corrección se rechaza (VAL-010) — **Aprobado**

**Pasos.** Comisión: `POST /partidos/d174b003-…/resultados` con `golesLocal 0`, `golesVisitante 3`,
`porDefault true` y motivo, primero **sin** `resolucionId` y luego con la resolución de EXP-2026-0102 (sin
sanción). Después, `GET /partidos/d174b003-…/resultados`.

**Esperado.** `403 VAL-010` en los dos casos; el partido sigue con una sola versión.

**Obtenido.** Sin resolución: `403 VAL-010` «Un resultado oficial solo se corrige con la resolución
disciplinaria que lo ordena.». Con la de EXP-2026-0102: `403 VAL-010` «La resolución del expediente
EXP-2026-0102 se dictó sin sanción: no ordena corregir un resultado.». El `GET` posterior devuelve solo la
versión 1 (1-0, `vigente: true`, origen `CEDULA`).

**Evidencia** · [`respuestas-api.txt`](evidencias/H-28/respuestas-api.txt) §V-1 y §V-1b.

### V-2 · Sin permiso no se corrige (VAL-015) — **Aprobado**

**Obtenido.** El Programador envía la corrección válida (con la resolución de EXP-2026-0101) y recibe `403
VAL-015` «Tu cuenta no tiene el permiso necesario para esta operación.»; no se crea versión.

### V-3 · Sin sesión no se corrige — **Aprobado**

**Obtenido.** El mismo `POST` sin encabezado `Authorization` responde `401 NO_AUTENTICADO` «Inicia sesión para
continuar.».

### CA-1 · La resolución crea una versión nueva vigente (RF-052) — **Aprobado**

**Pasos.** Comisión: `POST /partidos/d174b003-…/resultados` con `resolucionId` de EXP-2026-0101, `0-3`,
`porDefault true` y el motivo «Resolución del expediente EXP-2026-0101: Halcones alineó a un jugador suspendido;
se declara perdido por default (prueba H-28.3)».

**Esperado.** `201` con la versión 2 vigente, origen `RESOLUCION` y el folio del expediente.

**Obtenido.** `201`: versión 2, 0-3, `porDefault: true`, `vigente: true`, origen `RESOLUCION`, resolución
EXP-2026-0101. La auditoría registra un solo `CORREGIR_RESULTADO` (M-08) con ese motivo.

### CA-2 · La versión anterior se conserva (RN-024) — **Aprobado**

**Obtenido.** `GET /partidos/d174b003-…/resultados` devuelve dos versiones: v2 0-3 vigente (resolución) y **v1
1-0 `vigente: false`** (cédula). En la base, `resultados` conserva las dos filas de P3, igual que las dos de P1
corregido en H-28.2 (`base-de-datos.txt`, «Resultados del grupo»).

### CA-3 · La tabla refleja el resultado vigente (RN-022) — **Aprobado** · *Terminado cuando*

**Pasos.** Presidente, F-29 «Equipos» antes y después de la corrección; `GET /grupos/d1744000-…/tabla` antes y
después; F-29 «Histórico por jornada», jornada 2, y `GET /jornadas/d174a000-…-0002/tabla` después.

**Esperado.** La tabla vigente cambia como la calculada a mano (§2); la foto de la jornada 2 no cambia
(DEC-274: es la tabla al cierre).

**Obtenido.**

| Momento | 1.º | 2.º | 3.º | 4.º |
| --- | --- | --- | --- | --- |
| Antes (vigente) | Toros 3 (+2) | Pumas 3 (+1) | Lobos 3 (−1) | Halcones 3 (−2) |
| **Después (vigente)** | **Pumas 6 (+5)** | Toros 3 (+2) | Lobos 3 (−1) | **Halcones 0 (−6)** |
| Foto de la jornada 2, después | Toros 3 (+2) | Pumas 3 (+1) | Lobos 3 (−1) | Halcones 3 (−2) |

La pantalla y la API coinciden con la tabla a mano; `calcular_tabla()` da lo mismo en la base. La foto de la
jornada 2 conserva las cifras del cierre y la pantalla lo explica: «Esta foto conserva las posiciones de ese
momento. Si después se corrige un resultado, la foto no cambia».

**Evidencia** · [`CA3-tabla-antes.png`](evidencias/H-28/CA3-tabla-antes.png) ·
[`CA3-tabla-despues.png`](evidencias/H-28/CA3-tabla-despues.png) ·
[`CA3-foto-jornada-2-sin-cambios.png`](evidencias/H-28/CA3-foto-jornada-2-sin-cambios.png) ·
[`respuestas-api.txt`](evidencias/H-28/respuestas-api.txt) §E-0, §CA-3.

### CA-4 · El portal marca el resultado corregido (DEC-249) — **Aprobado**

**Pasos.** Sin sesión, a 360 px: `/resultados`; `GET /publico/resultados?grupoId=d1744000-…` antes y después.

**Obtenido.** Antes, P3 venía con `version: 1` y `corregido: false`; después, con `version: 2`, `corregido:
true` y el marcador 0-3 `porDefault: true`. La tarjeta de Halcones 0-3 Pumas muestra «Por default» y
«Corregido por resolución», sin desbordar los 360 px. La respuesta no trae el motivo, el folio ni datos
personales (RNF-012).

**Evidencia** · [`CA4-portal-corregido-360.png`](evidencias/H-28/CA4-portal-corregido-360.png) ·
[`respuestas-api.txt`](evidencias/H-28/respuestas-api.txt) §E-0 portal y §CA-4.

## 4. Pruebas automáticas relacionadas

`ResultadosIT` («RF-052 · RN-024 · RN-022: la corrección crea la versión 2 vigente, conserva la 1 y la tabla la
cuenta», «VAL-010: sin resolución, con una de otra temporada o sin sanción responde 403 y no crea versiones»,
«VAL-015: el Programador consulta las versiones pero no corrige»), `ResultadosServiceTest`,
`ResultadosControllerTest`, `TablaHistorialIT` («RF-051: la foto no cambia cuando después se corrige el
resultado; la tabla vigente sí») y `PortalResultados.test.tsx`.

## 5. Observaciones

- La pestaña de versiones de F-25 (H-28.2, SCRUM-352) todavía no está en `develop`; esta prueba usa la API para
  las versiones. Su evidencia visual quedó en el PR de H-28.2.
- La cuenta «Comisión de prueba» tiene en la base local los roles Comisión de Arbitraje y Comisión
  Disciplinaria; solo el segundo da `disciplina.expediente:RESOLVER`.
