# Prueba de aceptación · B-25 Configurar y jugar la liguilla

| Campo | Valor |
| --- | --- |
| Historia | B-25 · subtarea B-25.4 |
| Requisitos | RF-076, RF-077, RF-078, RF-079, RF-080, RF-081, UI-019, DEC-28, DEC-291 a DEC-300, DEC-303 a DEC-308 |
| Pantalla | B-05 (`/app/partidos/liguilla`) |
| API | `POST /api/v1/temporadas/{id}/parametros`, `GET /api/v1/grupos/{id}/tabla`, `GET` y `POST /api/v1/grupos/{id}/liguilla`, `POST /api/v1/jornadas`, `POST /api/v1/jornadas/{id}/partidos`, `POST /api/v1/cedulas/{id}/aprobacion` |
| Versión probada | `develop` en `44452b6` (B-22.1 #264), con las migraciones hasta `20261203150000` |
| Fecha | 2026-12-04 (21:00 a 21:09, hora de Morelia) |
| Ejecutó | Un agente de IA (OpenCode), con cuentas locales de prueba |
| Resultado global | **Aprobado**: 3 de 3 criterios (CA-1 a CA-3) y las 2 verificaciones (V-1 y V-2). Sin defectos |

**Terminado cuando (B-25.4):** evidencia de la configuración, los cruces generados y el avance de una fase
con resultados oficiales. → CA-1 (parámetros de la fase), CA-2 (clasificados y llaves) y CA-3 (semifinales,
final, campeón y subcampeón con cédulas aprobadas).

Criterios de B-25:

1. Configurar la fase final: clasificados, formato y criterio de empate (RF-076). → **CA-1**
2. Clasificar a los equipos según la tabla y generar las llaves (RF-077, RF-078). → **CA-2**
3. Resolver los empates por penales, conservar los avances y determinar campeón y subcampeón
   (RF-079, RF-080, RF-081). → **CA-3**

## 1. Entorno

PostgreSQL 17 local en Docker (contenedor `siglim-b25`, puerto 6543) con todas las migraciones de
`develop`; emisor local que imita Supabase Auth con JWKS en `127.0.0.1:54321`; backend en `:8080` y
frontend Vite en `:5173`, ambos de esta rama.

**Por qué no el compartido.** Generar la liguilla no se deshace (DEC-291) y aprobar las cédulas
oficializa resultados y deja auditoría permanente. **El proyecto compartido no se tocó.**

**Qué se sembró y qué se hizo por la API.** Los partidos de la fase regular con sus resultados y la
cédula ya enviada de cada partido de liguilla se prepararon por SQL, igual que en `LiguillaIT` y
`AvanceLiguillaIT`; la captura de la cédula (alineaciones, goles, marcador y envío) se prueba en
H-16/H-17. Todo lo demás es el camino real: parámetros, consulta de tabla, vista previa y generación
de la liguilla, alta de jornadas, programación de los partidos con `llaveId` y aprobación de las
cédulas por el árbitro central designado.

Respuestas en [`respuestas-api.txt`](evidencias/B-25/respuestas-api.txt) y lecturas de la base en
[`base-de-datos.txt`](evidencias/B-25/base-de-datos.txt).

## 2. Cuentas y datos de prueba

| Cuenta | Uso |
| --- | --- |
| **Administrador de la Liga** | Registra la versión 1 de los parámetros deportivos |
| **Programador de la Liga** | Consulta B-05, genera la liguilla y programa las jornadas y los partidos |
| **Árbitro central** (persona vinculada al perfil) | Aprueba las cédulas de los tres partidos |
| **Capturista** | Autor de las cédulas sembradas; su captura se cubre en H-16/H-17 |

Temporada «B-25 Liguilla» (`ACTIVA`), categoría «Primera Fuerza B-25», grupo A, cuatro equipos y una
cancha. La fase regular quedó así:

| Lugar | Equipo | PJ | Puntos | DG |
| --- | --- | --- | --- | --- |
| 1.º | Águilas B-25 | 3 | 9 | +3 |
| 2.º | Valladolid B-25 | 3 | 6 | +1 |
| 3.º | Camelinas B-25 | 3 | 3 | −1 |
| 4.º | Unión B-25 | 3 | 0 | −3 |

Parámetros de la liguilla (versión 1, `[DEMO]`): 4 clasificados, partido único y penales en caso de
empate.

| Partido | Llave | Resultado oficial |
| --- | --- | --- |
| Semifinal 1 · Águilas vs Unión | 1-1 | 2-0 |
| Semifinal 2 · Valladolid vs Camelinas | 1-2 | 1-1 (penales 4-3) |
| Final · Águilas vs Valladolid | 2-1 | 0-1 |

## 3. Escenarios

### E-0 · Punto de partida: tabla completa y liguilla sin generar — **Aprobado**

**Obtenido.** `GET /grupos/d250…0004/tabla` → `200` con Águilas 9, Valladolid 6, Camelinas 3 y Unión 0,
sin empates en el corte ni desempates por sorteo. `GET /grupos/d250…0004/liguilla` → `200` con
`fase: null`, los cuatro clasificados por siembra y la vista previa de la ronda 1: **1.º vs 4.º** y
**2.º vs 3.º**, sin bloqueos. La final aparece sin equipos y `programable: false`.

### CA-1 · Configurar la fase final (RF-076) — **Aprobado**

**Pasos.** El Administrador registra una versión nueva de los parámetros de la temporada con
`clasificadosLiguilla: 4`, `formatoLiguilla: PARTIDO_UNICO` y `empateLiguillaPorPenales: true`.

**Esperado.** Una versión nueva con esos valores, marcada como demostración y sin fijarlos en el
código (DEC-65, DEC-72); la pantalla B-05 los muestra en solo lectura con el aviso «No oficial» y
un enlace a F-11.

**Obtenido.** `POST /temporadas/d250…0001/parametros` → `201` con `Location: …/parametros/1`,
versión 1 y los tres valores. B-05 muestra «Parámetros · Versión 1, con la que se generó», la
etiqueta «NO OFICIAL», «Clasificados: 4 equipos», «Formato: Partido único» y «Empate: Penales». La
auditoría registra `REGISTRAR_PARAMETROS` con el motivo «Configuración de la liguilla B-25.4» y
`versionAnterior: null`.

**Evidencia** · [`respuestas-api.txt`](evidencias/B-25/respuestas-api.txt) §CA-1 ·
[`base-de-datos.txt`](evidencias/B-25/base-de-datos.txt) §1 y §8 (auditoría) ·
[`B-05-liguilla-concluida.png`](evidencias/B-25/B-05-liguilla-concluida.png) (resumen de parámetros).

### CA-2 · Clasificar y generar los cruces (RF-077, RF-078) — **Aprobado**

**Pasos.** Con la tabla de la fase regular, el Programador consulta la vista previa y confirma
«Generar liguilla». Después se programan los dos partidos de semifinales en una jornada de la fase.

**Esperado.** La liguilla toma a los cuatro primeros de la tabla, guarda su siembra y posición, genera
las dos semifinales (1.º vs 4.º y 2.º vs 3.º) y deja la final a la espera de los ganadores.

**Obtenido.** `POST /grupos/d250…0004/liguilla` → `200` con la fase
`9fc18a91-86e6-4ce8-b1fd-01934138efc3` en `EN_JUEGO` y las llaves:

| Llave | Ronda | Equipo A (local) | Equipo B |
| --- | --- | --- | --- |
| `4a680f1a-3448-4d9d-bafb-2253c5bb01a5` | 1-1 | Águilas B-25 (siembra 1) | Unión B-25 (siembra 4) |
| `e8ffb24b-f4be-49f3-858f-b05fcdf6eb14` | 1-2 | Valladolid B-25 (siembra 2) | Camelinas B-25 (siembra 3) |
| `75a75c9e-c3df-49e1-ae57-8e96bb41a2fb` | 2-1 | — | — |

La base guarda los cuatro clasificados con su siembra y posición (9, 6, 3 y 0 puntos) y la auditoría
`GENERAR_LIGUILLA` con la versión 1 de los parámetros y los cuatro equipos. Los partidos se
programaron con `POST /jornadas/{id}/partidos` y `llaveId`, en la jornada 1 de la fase:
`00203211-…` (10:00) y `0f793ac4-…` (12:00), ambos `PROGRAMADO`.

**Evidencia** · [`respuestas-api.txt`](evidencias/B-25/respuestas-api.txt) §CA-2 ·
[`base-de-datos.txt`](evidencias/B-25/base-de-datos.txt) §3, §4, §5 y §8 ·
[`B-05-liguilla-concluida.png`](evidencias/B-25/B-05-liguilla-concluida.png) (cuadro de cruces).

### CA-3 · Avanzar con resultados oficiales hasta campeón y subcampeón (RF-079 a RF-081, UI-019) — **Aprobado**

**Pasos.** Aprobar la cédula de cada semifinal; comprobar que la final se llena y se puede programar;
programarla; aprobar su cédula; consultar la liguilla y la pantalla B-05.

**Esperado.** El ganador de cada llave avanza a la siguiente, la final se ordena por siembra, el
empate de la semifinal 2 se resuelve por los penales de la cédula, y al aprobar la final la fase queda
`CONCLUIDA` con campeón y subcampeón. Sin empates sin penales ni penales empatados (DEC-297).

**Obtenido.** Las tres aprobaciones respondieron `200` y dejaron el partido `FINALIZADO` y la cédula
`APROBADA`:

- Semifinal 1, **2-0**: avanza Águilas; auditoría `AVANZAR_LLAVE` con `porPenales: false`.
- Semifinal 2, **1-1 y penales 4-3**: avanza Valladolid; `AVANZAR_LLAVE` con `porPenales: true`.
- Final, **0-1**: avanza y gana Valladolid; `AVANZAR_LLAVE` sin llave siguiente y `CONCLUIR_FASE`
  con `campeonId` de Valladolid y `subcampeonId` de Águilas.

La vista previa mostraba la final sin equipos; tras las dos semifinales ya tenía a Águilas en A y
Valladolid en B (ordenados por siembra) y `programable: true`. La consulta final devuelve la fase
`CONCLUIDA`, campeón **Valladolid B-25**, subcampeón **Águilas B-25**, las tres llaves con su partido
`FINALIZADO`, resultado `oficial: true` y `programable: false`. B-05 muestra el mismo cuadro, el
marcador con penales, las etiquetas «OFICIAL», «FINALIZADO» y la franja de campeón y subcampeón.

**Evidencia** · [`respuestas-api.txt`](evidencias/B-25/respuestas-api.txt) §CA-3 ·
[`base-de-datos.txt`](evidencias/B-25/base-de-datos.txt) §2, §4, §5, §6, §7 y §8 ·
[`B-05-liguilla-concluida.png`](evidencias/B-25/B-05-liguilla-concluida.png).

### V-1 · La liguilla no se regenera (DEC-291) — **Aprobado**

**Obtenido.** Un segundo `POST /grupos/d250…0004/liguilla` → `409 RF-076` «La liguilla de este grupo ya
se generó y no se vuelve a generar. Consulta sus llaves.». No se creó otra fase ni se tocaron las
llaves; B-05 no ofrece «Generar liguilla» cuando la fase ya existe.

### V-2 · Sin sesión — **Aprobado**

**Obtenido.** `GET /grupos/d250…0004/liguilla` sin `Authorization` → `401 NO_AUTENTICADO` «Inicia
sesión para continuar.».

## 4. Pruebas automáticas relacionadas

- `LiguillaServiceTest`, `SiembraTest`, `LiguillaControllerTest` y `LiguillaIT`: vista previa,
  clasificados, generación, bloqueos, permisos y contrato de la consulta.
- `AvanceLlaveTest`, `AvanceLiguillaServiceTest` y `AvanceLiguillaIT`: ganador por goles o penales,
  orden por siembra, llenado de la final, campeón y subcampeón, auditorías `AVANZAR_LLAVE` y
  `CONCLUIR_FASE`, y rechazo del empate sin penales (`422 RF-047`).
- `PantallaLiguilla.test.tsx`: ruta, permisos, vista previa, generación y cuadro de B-05.

## 5. Observaciones

- La configuración usó **4 clasificados** porque el grupo de prueba tiene cuatro equipos; el valor es
  configurable y no está fijo en el código (DEC-65, DEC-72). El formato y el criterio de empate también
  son configuración de la temporada.
- El mecanismo de la liguilla (DEC-291 a DEC-300) y la pantalla B-05 (DEC-303 a DEC-308) siguen
  marcados **[PROPUESTA]** en el registro de decisiones, aunque el profesor confirmó el formato
  (partido único y penales) el 3-dic-2026. Esta prueba valida lo implementado, no aprueba esas
  decisiones.
- La captura de la cédula se sembró por SQL para aislar B-25; el flujo completo de captura y envío
  está cubierto por las pruebas de aceptación H-16/H-17. La aprobación sí se ejerció por la API con
  el árbitro central designado, que es la regla de RF-123/RF-124.

## 6. Conclusión

B-25.4 queda **aprobada**: hay evidencia de la configuración (CA-1), de los clasificados y cruces
generados (CA-2) y del avance de la fase con resultados oficiales hasta campeón y subcampeón (CA-3),
en la API, la base de datos y la pantalla B-05. No se encontraron defectos.
