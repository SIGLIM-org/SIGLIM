# Prueba de aceptación · B-16 Conservar el histórico de la tabla por jornada

| Campo | Valor |
| --- | --- |
| Historia | B-16 (SCRUM-225) · subtarea B-16.3 (SCRUM-461) |
| Requisitos | RF-051, RF-052, RN-022, RF-093, VAL-015, VAL-024, DEC-274, DEC-300 |
| Pantalla | F-29 interna (`/app/partidos/tabla`, pestaña «Histórico por jornada») |
| API | `GET /api/v1/grupos/{id}/tabla/historial` y `GET /api/v1/jornadas/{id}/tabla` |
| Versión probada | `develop` en `573c202` (incluye B-16.1 #244, B-16.2 y B-25.2 #259), con las migraciones hasta `20261203090000` |
| Fecha | 2026-12-03 (01:45 a 01:55, hora de Morelia) |
| Ejecutó | Un agente de IA (Claude), a petición de Israel; manejó el navegador y la API con cuentas locales de prueba |
| Resultado global | **Aprobado**: 2 de 2 criterios (CA-1 y CA-2) y las 2 verificaciones (V-1 y V-2). Sin defectos; una observación (§5) |

**Terminado cuando (SCRUM-461):** evidencia de dos jornadas con tablas distintas consultables. → CA-1 (la
jornada 1 y la jornada 2 tienen cada una su foto, con posiciones distintas, en la pantalla y en la API).

Criterios de B-16 (RF-051):

1. Al cerrar cada jornada se guarda la tabla de ese momento y se puede consultar después. → **CA-1**
2. Consultar una jornada pasada no altera la tabla vigente, que se sigue calculando (RN-022). → **CA-2**

## 1. Entorno

Igual que la [prueba H-28.3](H-28-correccion-resultado.md#1-entorno), ejecutada en la misma sesión justo
después de esta: PostgreSQL local en Docker (`siglim-b173`) con todas las migraciones de `develop`, servidor
local que imita Supabase Auth, backend y frontend de esta rama, y el panel de navegador de la app de escritorio
de Claude a 1280 px con la sesión del Presidente.

**Por qué no el compartido.** Para cerrar una jornada hay que aprobar las cédulas de todos sus partidos; la foto
y el `GUARDAR_TABLA_HISTORIAL` de la auditoría son permanentes (`UNIQUE (jornada_id)`, sin flujo para
borrarlos). **El proyecto compartido no se tocó.**

**Cómo se cierran las jornadas.** Con el flujo real de la cédula, por la API: la Capturista abre la cédula,
captura alineaciones, goles y marcador y la envía; la Árbitra la aprueba. Es el camino normal del oyente de
`CedulaAprobada`. Respuestas en [`respuestas-api.txt`](evidencias/B-16/respuestas-api.txt) y lecturas de la base
en [`base-de-datos.txt`](evidencias/B-16/base-de-datos.txt).

## 2. Cuentas y datos de prueba

| Cuenta | Uso |
| --- | --- |
| **Capturista** y **Árbitra** de prueba | Capturan y aprueban las cédulas que cierran las jornadas |
| **Presidente** de prueba | Consulta F-29 y la API (`partidos.partido:CONSULTAR`, ámbito liga) |
| **Programador** de prueba | Consulta la foto con su propio permiso de consulta |

Grupo A de «Libre (prueba B-17)», temporada activa con parámetros de demostración (3/1/0):

| Jornada | Partido | Resultado vigente | Situación al empezar |
| --- | --- | --- | --- |
| 1 | P1 Halcones vs Toros | 0-3 por default (corregido por resolución en H-28.2) | `FINALIZADO` |
| 1 | P2 Pumas vs Lobos | — | `EN_CURSO` → se aprueba **2-0** |
| 2 | P3 Halcones vs Pumas | 1-0 | `FINALIZADO` (aprobado en B-17.3) |
| 2 | P4 Toros vs Lobos | — | `EN_CURSO` → se aprueba **0-1** |

## 3. Escenarios

### E-0 · Antes de cerrar no hay fotos — **Aprobado**

**Obtenido.** `GET /grupos/d1744000-…/tabla/historial` → `200 []`. `GET /jornadas/d174a000-…-0001/tabla` →
`409 RF-051` «La jornada 1 todavía no ha cerrado: la tabla se guarda cuando todos sus partidos están
finalizados o cancelados y al menos uno se finalizó.».

### CA-1 · Dos jornadas cerradas con tablas distintas y consultables (RF-051) — **Aprobado** · *Terminado cuando*

**Pasos.**

1. Aprobar la cédula de P2 (2-0): cierra la jornada 1. Aprobar la de P4 (0-1): cierra la jornada 2.
2. Presidente: `GET /grupos/d1744000-…/tabla/historial`, `GET /jornadas/…-0001/tabla` y `GET /jornadas/…-0002/tabla`.
3. F-29 → «Histórico por jornada»: elegir «Jornada 1» y «Jornada 2» en el selector «Jornada cerrada».

**Esperado.** Una foto por jornada, cada una con la tabla al momento de su cierre y distintas entre sí; dos
`GUARDAR_TABLA_HISTORIAL` en la auditoría.

**Obtenido.** Cada aprobación respondió `200` (partido `FINALIZADO`, cédula `APROBADA`) y dejó un
`GUARDAR_TABLA_HISTORIAL` con el motivo «Tabla guardada automáticamente al cerrar la jornada». El historial
lista las jornadas 1 y 2. Las dos fotos:

| Foto | 1.º | 2.º | 3.º | 4.º |
| --- | --- | --- | --- | --- |
| Jornada 1 (01:49:58) | Toros 3 · PJ 1 · +3 | Pumas 3 · PJ 2 · +1 | Halcones 3 · PJ 2 · −2 | **Lobos 0** · PJ 1 · −2 |
| Jornada 2 (01:50:14) | Toros 3 · PJ 2 · +2 | Pumas 3 · PJ 2 · +1 | **Lobos 3** · PJ 2 · −1 | Halcones 3 · PJ 2 · −2 |

La pantalla muestra «Foto guardada · Guardada el 3 dic 2026, 01:49» (o 01:50), el título «Jornada N · Libre
(prueba B-17) · Grupo A» y el aviso «La tabla quedó congelada al cerrar la jornada N», con las mismas cifras que
la API. El Programador obtiene la misma foto de la jornada 1 con su permiso de consulta.

**Evidencia** · [`CA1-jornada-1.png`](evidencias/B-16/CA1-jornada-1.png) ·
[`CA1-jornada-2.png`](evidencias/B-16/CA1-jornada-2.png) ·
[`respuestas-api.txt`](evidencias/B-16/respuestas-api.txt) §E-1, §CA historial, §J1 y §J2.

### CA-2 · La tabla vigente se sigue calculando (RN-022) — **Aprobado**

**Obtenido.** Recién cerrada la jornada 2, `GET /grupos/d1744000-…/tabla` coincide con su foto (Toros, Pumas,
Lobos, Halcones). Después de la corrección de H-28.3, la tabla vigente pasa a Pumas 6, Toros 3, Lobos 3,
Halcones 0, mientras la foto se queda igual (V-2).

### V-1 · Rechazos de la consulta — **Aprobado**

**Obtenido.** Jornada inexistente → `404 NO_ENCONTRADO` «El recurso no existe o no tienes acceso a él.» (VAL-024).
Sin sesión → `401 NO_AUTENTICADO`.

### V-2 · La foto no cambia al corregir después un resultado (RF-052, DEC-274) — **Aprobado**

**Pasos.** Tras corregir P3 (jornada 2) de 1-0 a 0-3 por default en H-28.3, volver a consultar la jornada 2.

**Obtenido.** `GET /jornadas/…-0002/tabla` y F-29 siguen mostrando Toros 3, Pumas 3, Lobos 3, Halcones 3, igual
que al cierre; la pantalla lo explica («Si después se corrige un resultado, la foto no cambia»).

**Evidencia** · [`V2-foto-tras-correccion.png`](evidencias/B-16/V2-foto-tras-correccion.png) ·
[`respuestas-api.txt`](evidencias/B-16/respuestas-api.txt) §V-2.

## 4. Pruebas automáticas relacionadas

`TablaHistorialIT` («RF-051: al cerrar la jornada guarda la tabla, la audita y GET /jornadas/{id}/tabla la
devuelve», «RF-051: una jornada con un partido pendiente responde 409 y no guarda foto», «RF-051: la foto no
cambia cuando después se corrige el resultado; la tabla vigente sí», «RF-051 · DEC-274: cancelar el último
partido pendiente cierra la jornada y guarda su tabla», «DEC-300: cerrar una jornada de liguilla no guarda foto
y no aparece en el historial») y `TablaHistorialServiceTest`.

## 5. Observaciones

- **La foto es la tabla al momento del cierre, no la tabla «hasta esa jornada».** P3 (jornada 2) ya estaba
  aprobado cuando cerró la jornada 1, así que la foto de la jornada 1 lo incluye (Halcones y Pumas con PJ 2).
  Es lo que dicen RF-051 y DEC-274; si la Liga quiere la tabla acumulada solo hasta los partidos de cada
  jornada, sería un cambio de regla para decidir aparte.
- Un primer intento de cerrar las jornadas cancelando P2 y P4 respondió `409 RF-046` («Un partido EN_CURSO no
  puede pasar a CANCELADO»), como manda DEC-23; por eso se cerraron con la cédula.
