# Prueba de aceptación · H-18 Consultar la tabla de posiciones con desempates y sorteo

| Campo | Valor |
| --- | --- |
| Historia | H-18 (SCRUM-195) · subtarea H-18.3 (SCRUM-318) · Sprint 4 · Must · High · 2 SP |
| Requisitos | RF-049, RF-050, RF-053, RF-055, VAL-011, UI-012, RN-022, DEC-27 |
| Pantalla | F-29 interna (`/app/partidos/tabla`) |
| API | `GET /api/v1/grupos/{id}/tabla` y `POST /api/v1/grupos/{id}/sorteos` (convenciones de API §6.8, «Tabla de posiciones interna y sorteo») |
| Versión probada | `develop` en `aadf099` (incluye H-18.1 #238 y H-18.2 #242), con las migraciones hasta `20261201170000` |
| Fecha | 2026-12-02 (14:44 a 14:48, hora de Morelia) |
| Ejecutó | López Meza Leonardo (Scrum Master y responsable de calidad), con capturas de Claude |
| Resultado global | **Aprobado**: 4 de 4 criterios (CA-1 a CA-4) y las 6 verificaciones (V-1, V-2a, V-2b, V-3, V-4 y E-0). Sin defectos; una observación de presentación (§6) |

**Terminado cuando (SCRUM-318):** evidencia con empates. → CA-2 (empates que deciden los criterios), CA-3
(empate que solo decide el sorteo) y V-3 (empate que se queda sin decidir porque los criterios no incluyen el
sorteo).

Criterios de aceptación de H-18 ([plan de sprints](../../planning/sprint-plan.md)):

1. Dado un grupo con resultados oficiales, cuando se consulta, entonces muestra PJ, PG, PE, PP, GF, GC, DG y
   puntos según los parámetros (RF-049). → **CA-1**
2. Dados equipos empatados, cuando se aplican los criterios, entonces el orden sigue la configuración y nunca
   el nombre del equipo (RF-050). → **CA-2**
3. Dado un empate persistente, cuando se registra el sorteo, entonces la tabla lo aplica. → **CA-3**
4. Los indicadores calculados se distinguen del dato oficial (RF-055). → **CA-4**

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | **Local y efímera**: PostgreSQL 17 en Docker (`postgres:17-alpine`, contenedor `siglim-h18`, puerto 55432), con `supabase/pruebas/mock_supabase.sql`, todas las migraciones de `develop` (deteniéndose ante el primer error) y una semilla de la prueba. Los scripts viven fuera del repositorio |
| Autenticación | Supabase Auth **real** del proyecto compartido: el backend valida el JWT con su JWKS y busca el perfil por `usuario_auth_id` en la base local, donde la semilla vincula las dos cuentas de prueba |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080` con `DB_URL`, `DB_USERNAME` y `DB_PASSWORD` de la base local como variables de entorno (tienen prioridad sobre `backend/.env`); `SUPABASE_URL` y `SIGLIM_LIGA_ID` sin cambios |
| Frontend | `npm run dev` en Vite, proxy hacia el backend, sin cambios |
| Navegador | Google Chrome en Windows (Claude in Chrome). Dos sesiones a la vez: **A** en `http://localhost:5173` (Presidente) y **B** en `http://[::1]:5173` (Programador); cada origen guarda su sesión |

**Por qué no el compartido.** El sorteo es permanente: la aplicación no tiene un flujo para retirarlo y
quitarlo a mano dejaría su `REGISTRAR_SORTEO` en la auditoría, que no se borra; un sorteo de prueba quedaría
fijo en el grupo que se usará en la demo del 9 de diciembre. Además, cada empate exige resultados oficiales, y en el compartido cada uno pasa por el flujo
completo de la cédula (designación, partido en curso, captura, alineación y aprobación del árbitro); armar
tres grupos con empates a propósito dejaría catorce partidos y resultados de prueba que tampoco se pueden
borrar (RN-020, RN-024). **El proyecto compartido no se alteró**: solo se usó su servicio de autenticación para
iniciar sesión.

**Cómo se prepara la base.** `levantar_base_h18.sh` recrea el contenedor y la base, aplica el mock y las 22
migraciones con `ON_ERROR_STOP`, luego `semilla_h18.sql` y `verificar_h18.sql`. Los partidos y resultados se
insertan sin triggers (`session_replication_role = replica`, origen `RESOLUCION`), la técnica de
`supabase/pruebas/prueba_tabla.sql`, porque el objeto de la prueba es la tabla y no la cédula; a diferencia de
ese script, cada resultado apunta a una resolución real (un expediente `MANUAL` por temporada, resuelto sin
sanción) y la verificación comprueba que no quede ninguna referencia huérfana. La instrucción de arranque y
apagado está en el `LEEME.md` de los archivos de la prueba.

**Cómo se documentan las llamadas a la API.** Se llaman con `fetch` desde la página, con el token de la
sesión que corresponde. Las respuestas se copian en [`respuestas-api.txt`](evidencias/H-18/respuestas-api.txt)
y, para la captura, se muestran en un panel superpuesto («Prueba H-18.3 · …») escrito solo para la evidencia;
no forma parte de SIGLIM. Las lecturas de la base van en
[`base-de-datos.txt`](evidencias/H-18/base-de-datos.txt). Los identificadores largos se abrevian
(`b1800005-…-0002`).

## 2. Cuentas y datos de prueba

Las cuentas se identifican por su rol; sus correos y contraseñas no se publican en el repositorio.

| Cuenta | Rol y ámbito | Permisos relevantes | Sesión |
| --- | --- | --- | --- |
| **Presidente** («Presidente Lio») | Presidente del Comité Ejecutivo · Liga | `partidos.partido:CONSULTAR`, `temporadas.temporada:CONSULTAR`, `partidos.sorteo:REGISTRAR`, `auditoria.registro:CONSULTAR` | A |
| **Programador** («Programador de pruebas») | Programador de partidos · Liga | `partidos.partido:CONSULTAR`, `temporadas.temporada:CONSULTAR`; **sin** `partidos.sorteo:REGISTRAR` | B |

Datos ficticios, todos en la categoría «Libre (prueba H-18)» y una sola cancha:

| Temporada | Estado | Parámetros vigentes | Grupos |
| --- | --- | --- | --- |
| **T1** «Temporada prueba H-18» | `ACTIVA` | Versión 1, **de demostración** (`es_demo = true`); victoria 3, empate 1, derrota 0; desempate: Puntos → Diferencia de goles → Goles a favor → Enfrentamiento directo → Menos expulsiones → Sorteo | A y B |
| **T2** «Temporada prueba H-18 sin sorteo» | `CERRADA` | Versión 1, **oficial** (`es_demo = false`); 3/1/0; desempate: Puntos → Diferencia de goles → Goles a favor (sin sorteo) | A |

Partidos `FINALIZADO` con resultado oficial vigente (versión 1); jornadas `PUBLICADO`:

| Grupo | Partidos |
| --- | --- |
| T1 · Grupo A (Águilas, Búhos, Coyotes, Delfines, Halcones, Zorros) | Águilas 1-0 Búhos · Coyotes 1-0 Delfines · Zorros 2-0 Halcones · Delfines 1-0 Águilas · Halcones 3-1 Búhos · Zorros 1-1 Coyotes · Zorros 2-0 Búhos · Coyotes 1-0 Búhos |
| T1 · Grupo B (Alfa, Beta, Zeta, Omega, Sigma) | Zeta 1-0 Alfa · Alfa 1-0 Beta · Beta 1-0 Zeta (Omega y Sigma sin partidos) |
| T2 · Grupo A (Rayos, Truenos, Centellas) | Rayos 1-0 Truenos · Truenos 1-0 Centellas · Centellas 1-0 Rayos |

**Tabla esperada, calculada a mano** (antes del sorteo):

T1 · Grupo A

| Pos | Equipo | PJ | G | E | P | GF | GC | DG | Pts | Definido por |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | Zorros | 3 | 2 | 1 | 0 | 5 | 1 | +4 | 7 | Diferencia de goles (empate en 7 con Coyotes) |
| 2 | Coyotes | 3 | 2 | 1 | 0 | 3 | 1 | +2 | 7 | Diferencia de goles |
| 3 | Halcones | 2 | 1 | 0 | 1 | 3 | 3 | 0 | 3 | Goles a favor (empate en 3 y DG 0 con Delfines y Águilas) |
| 4 | Delfines | 2 | 1 | 0 | 1 | 1 | 1 | 0 | 3 | Enfrentamiento directo (Delfines 1-0 Águilas) |
| 5 | Águilas | 2 | 1 | 0 | 1 | 1 | 1 | 0 | 3 | Enfrentamiento directo |
| 6 | Búhos | 4 | 0 | 0 | 4 | 1 | 7 | −6 | 0 | — (sin empate en puntos) |

T1 · Grupo B

| Pos | Equipo | PJ | G | E | P | GF | GC | DG | Pts | Definido por |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | Alfa | 2 | 1 | 0 | 1 | 1 | 1 | 0 | 3 | Empate pendiente: iguales en DG, GF, enfrentamiento directo (3 pts cada uno) y expulsiones → sorteo |
| 1 | Beta | 2 | 1 | 0 | 1 | 1 | 1 | 0 | 3 | Empate pendiente |
| 1 | Zeta | 2 | 1 | 0 | 1 | 1 | 1 | 0 | 3 | Empate pendiente |
| 4 | Omega | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | Comparten el 4.º; no es empate pendiente porque no han jugado **[PROPUESTA]** |
| 4 | Sigma | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | Ídem |

T2 · Grupo A

| Pos | Equipo | PJ | G | E | P | GF | GC | DG | Pts | Definido por |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | Centellas | 2 | 1 | 0 | 1 | 1 | 1 | 0 | 3 | Empate que persiste; los criterios no incluyen el sorteo |
| 1 | Rayos | 2 | 1 | 0 | 1 | 1 | 1 | 0 | 3 | Ídem |
| 1 | Truenos | 2 | 1 | 0 | 1 | 1 | 1 | 0 | 3 | Ídem |

> **Los datos están hechos para que el nombre no pueda explicar el orden.** En cada desempate de T1 queda
> arriba el equipo que va **después** en orden alfabético: Zorros sobre Coyotes, Halcones sobre Delfines y
> Águilas, Delfines sobre Águilas. Si la tabla ordenara por nombre, saldría al revés. En los empates totales
> (T1-B y T2) los equipos comparten la posición y el nombre solo ordena la presentación de las filas, nunca
> la posición (RF-050).

Después del sorteo de CA-3 (orden Beta, Zeta, Alfa), T1 · Grupo B queda: 1 Beta, 2 Zeta, 3 Alfa, 4 Omega,
4 Sigma.

## 3. Escenarios

Se ejecutan en este orden: los rechazos (V-1, V-3, V-2a y V-4) van antes de CA-3 porque necesitan el empate
del Grupo B sin resolver, y V-2b va al final porque necesita el sorteo ya registrado.

### E-0 · Estado inicial de la base — **Aprobado**

**Pasos**

1. `bash ../archivos-prueba/H-18/levantar_base_h18.sh` desde la raíz del repositorio.
2. Guardar la salida de `verificar_h18.sql` en `base-de-datos.txt` §E-0.
3. Arrancar backend y frontend como indica el `LEEME.md`; en la sesión A, `fetch` `GET
   /api/v1/temporadas?pagina=0&tamano=100`.

**Resultado esperado**

- 22 migraciones aplicadas sin errores; «Verificación H-18 completada sin diferencias.».
- `calcular_tabla()` de los tres grupos igual a las tablas de §2, con las comprobaciones «OK · T1 Grupo A
  coincide…», «OK · T1 Grupo B…» y «OK · T2 Grupo A…».
- Permisos: el Presidente tiene `partidos.sorteo:REGISTRAR`, `partidos.partido:CONSULTAR`,
  `temporadas.temporada:CONSULTAR` y `auditoria.registro:CONSULTAR`; el Programador las dos de consulta y no el
  sorteo.
- 14 partidos `FINALIZADO` con resultado vigente v1 y referencias válidas; T1 `ACTIVA`, T2 `CERRADA`.
- `sorteos_desempate` con **0 filas** y `auditoria` vacía.
- La API lista solo las dos temporadas H-18 (prueba de que el backend usa la base local).

**Resultado obtenido:** como se esperaba. `levantar_base_h18.sh` aplicó las 22 migraciones y terminó con
«Verificación H-18 completada sin diferencias.», con las ocho comprobaciones `OK` (tres tablas, permisos,
asignaciones, 14 partidos con referencias válidas, estados de T1 y T2, `sorteos_desempate` y `auditoria`
vacías). En la sesión A, `GET /api/v1/temporadas` respondió `200` con **solo** «Temporada prueba H-18»
(`ACTIVA`) y «Temporada prueba H-18 sin sorteo» (`CERRADA`), `totalElementos: 2`.

> Antes de empezar se detectó que el backend seguía conectado al compartido (las variables de la base no se
> habían aplicado en la terminal): con la sesión que quedaba de B-20, `GET /temporadas` respondió `403` en vez
> de `401`. Se reinició con las variables de `LEEME.md` **antes de cualquier escritura**, y desde ese momento
> todas las llamadas fueron a la base local. En el compartido no se registró nada.

**Evidencia** · [`base-de-datos.txt`](evidencias/H-18/base-de-datos.txt) §E-0 ·
[`respuestas-api.txt`](evidencias/H-18/respuestas-api.txt) §E-0.

**Pruebas automáticas relacionadas** · `prueba_tabla.sql` («DEC-27: triple empate total (también en
enfrentamiento directo) comparte la posición 1», «DEC-27: el sorteo registrado decide el triple empate»,
«DEC-27: el enfrentamiento directo separa a Alfa y Beta»).

### CA-1 · El Grupo A muestra PJ a puntos según los parámetros (RF-049, RF-053) — **Aprobado**

> Dado un grupo con resultados oficiales, cuando se consulta, entonces muestra PJ, PG, PE, PP, GF, GC, DG y
> puntos según los parámetros.

**Pasos**

1. A · Presidente: **Partidos → Tabla de posiciones** (`/app/partidos/tabla`), sin elegir nada.
2. Revisar los selectores, el encabezado de la tabla y cada fila.
3. `fetch` `GET /api/v1/grupos/b1800005-…-0001/tabla`.

**Resultado esperado**

- Por omisión, **Temporada** «Temporada prueba H-18 (activa)» y **Categoría y grupo** «Libre (prueba H-18) ·
  Grupo A» (la temporada activa y su primer grupo); la pestaña «Equipos» activa.
- Título «Libre (prueba H-18) · Grupo A» y, debajo, el resumen de parámetros: «Temporada prueba H-18 ·
  Parámetros versión 1 · No oficial · Victoria 3 · Empate 1 · Derrota 0».
- Columnas Pos, Equipo, PJ, PG, PE, PP, GF, GC, Exp, DG, Pts y «Calculado / Efect.».
- 6 filas, iguales a la tabla a mano de §2: Zorros 1 (3, 2, 1, 0, 5, 1, Exp 0, +4, **7**), Coyotes 2 (3, 2, 1,
  0, 3, 1, 0, +2, **7**), Halcones 3 (2, 1, 0, 1, 3, 3, 0, 0, **3**), Delfines 4 (2, 1, 0, 1, 1, 1, 0, 0, **3**),
  Águilas 5 (2, 1, 0, 1, 1, 1, 0, 0, **3**), Búhos 6 (4, 0, 0, 4, 1, 7, 0, −6, **0**). Los puntos son
  PG × 3 + PE × 1 + PP × 0 de la versión 1.
- API: `200`, `Cache-Control: no-store`; `parametros` = `{ version: 1, esDemo: true, puntosVictoria: 3,
  puntosEmpate: 1, puntosDerrota: 0, criteriosDesempate: [PUNTOS, DIFERENCIA_GOLES, GOLES_FAVOR,
  ENFRENTAMIENTO_DIRECTO, MENOS_EXPULSIONES, SORTEO], admiteSorteo: true }`; `filas` en el mismo orden y con
  las mismas cifras (`pj`, `pg`, `pe`, `pp`, `gf`, `gc`, `dg`, `puntos`, `expulsiones`); `empatesPendientes: []`.

**Resultado obtenido:** como se esperaba. Al abrir la pantalla quedaron seleccionadas «Temporada prueba H-18
(activa)» y «Libre (prueba H-18) · Grupo A», con la pestaña «Equipos». El resumen dice «Temporada prueba H-18
· Parámetros versión 1 · No oficial · Victoria 3 · Empate 1 · Derrota 0» y las seis filas coinciden cifra por
cifra con la tabla calculada a mano (Zorros 7, Coyotes 7, Halcones 3, Delfines 3, Águilas 3, Búhos 0). La API
respondió `200` con `Cache-Control: no-store`, los mismos parámetros (`esDemo: true`, `admiteSorteo: true`),
las mismas cifras en el mismo orden y `empatesPendientes: []`.

**Evidencia** · [`CA1-grupo-a-tabla.png`](evidencias/H-18/CA1-grupo-a-tabla.png) · [`respuestas-api.txt`](evidencias/H-18/respuestas-api.txt) §CA-1.

**Pruebas automáticas relacionadas** · `TablaPosicionesServiceTest` («RF-049: la tabla trae las filas de
calcular_tabla con la versión de parámetros y esDemo»), `TablaPosicionesControllerTest` («RF-049: GET
/grupos/{id}/tabla devuelve filas, parámetros con esDemo e indicadores aparte, sin caché»),
`PantallaTablaPosiciones.test.tsx` («H-18 criterio 1 · RF-049 · DEC-270: con la temporada activa y su primer
grupo, muestra PJ a puntos en el orden del backend»).

### CA-2 · Los empates siguen los criterios configurados y nunca el nombre (RF-050) — **Aprobado**

> Dados equipos empatados, cuando se aplican los criterios, entonces el orden sigue la configuración y nunca
> el nombre del equipo.

**Pasos**

1. A · Presidente, T1 · Grupo A: revisar las insignias bajo el nombre de cada equipo.
2. Pasar el puntero (o el foco con Tab) por la insignia de **Delfines** para abrir su tooltip; Esc lo cierra.
3. Revisar el bloque «Orden de desempate» bajo la tabla.
4. En la respuesta de CA-1, revisar `definidoPor` de cada fila.
5. Cambiar **Temporada** a «Temporada prueba H-18 sin sorteo» (Grupo A) y `fetch` `GET
   /api/v1/grupos/b1800005-…-0003/tabla`.

**Resultado esperado**

- Insignias (texto de `etiquetaCriterio`, en mayúsculas por estilo): **Zorros** y **Coyotes** «Diferencia de
  goles»; **Halcones** «Goles a favor»; **Delfines** y **Águilas** «Enfrentamiento directo»; **Búhos** sin
  insignia (no empató en puntos).
- Tooltip de Delfines: «Desempate definido por **enfrentamiento directo**: Resultado de los partidos entre los
  equipos empatados. Fue el primer criterio, en el orden configurado, que separó a este equipo de los que tenían
  sus mismos puntos.». El botón se anuncia como «Delfines: desempate por enfrentamiento directo».
- El orden es el **contrario** al alfabético en cada empate (Zorros sobre Coyotes; Halcones sobre Delfines y
  Águilas; Delfines sobre Águilas): lo decide el criterio, no el nombre.
- «Orden de desempate»: «1 Puntos · 2 Diferencia de goles · 3 Goles a favor · 4 Enfrentamiento directo · 5 Menos
  expulsiones · 6 Sorteo», con la nota «PJ a puntos y expulsiones son dato oficial: solo cuentan partidos con
  resultado oficial. La efectividad (puntos obtenidos entre puntos posibles) es un indicador calculado y no
  decide posiciones.».
- API (T1-A): `definidoPor` `DIFERENCIA_GOLES` en Zorros y Coyotes, `GOLES_FAVOR` en Halcones,
  `ENFRENTAMIENTO_DIRECTO` en Delfines y Águilas, `null` en Búhos; `ordenSorteo` `null` en todas.
- T2 · Grupo A: Centellas, Rayos y Truenos comparten la **posición 1** (las tres filas con «1»), cada una con la
  insignia «Empate» y sin insignia de criterio; ninguno queda arriba por su nombre. «Orden de desempate»: «1
  Puntos · 2 Diferencia de goles · 3 Goles a favor». API: las tres con `posicion: 1` y `definidoPor: null`, y un
  `empatesPendientes` con `posicion: 1` y los tres equipos.

**Resultado obtenido:** como se esperaba. Zorros y Coyotes llevan «Diferencia de goles», Halcones «Goles a
favor», Delfines y Águilas «Enfrentamiento directo» y Búhos ninguna insignia. Con el puntero sobre la insignia
de Delfines se abrió el tooltip con el texto esperado. En cada empate el orden es el contrario al alfabético.
El bloque dice «Orden de desempate 1 Puntos 2 Diferencia de goles 3 Goles a favor 4 Enfrentamiento directo 5
Menos expulsiones 6 Sorteo» con la nota de dato oficial e indicador calculado. La API trae `definidoPor`
`DIFERENCIA_GOLES` (Zorros, Coyotes), `GOLES_FAVOR` (Halcones), `ENFRENTAMIENTO_DIRECTO` (Delfines, Águilas) y
`null` (Búhos), y `ordenSorteo: null` en todas. En T2 · Grupo A, Centellas, Rayos y Truenos comparten la
posición 1 con la insignia «Empate» y sin insignia de criterio; el orden de desempate es «1 Puntos 2 Diferencia
de goles 3 Goles a favor». La API: las tres con `posicion: 1` y `definidoPor: null`, y `empatesPendientes` con
los tres equipos en la posición 1.

**Evidencia** · [`CA2-insignias-grupo-a.png`](evidencias/H-18/CA2-insignias-grupo-a.png) · [`CA2-tooltip-enfrentamiento-directo.png`](evidencias/H-18/CA2-tooltip-enfrentamiento-directo.png) ·
[`CA2-t2-empate-compartido.png`](evidencias/H-18/CA2-t2-empate-compartido.png) · [`respuestas-api.txt`](evidencias/H-18/respuestas-api.txt) §CA-2.

**Pruebas automáticas relacionadas** · `DefinicionDesempatesTest` («RF-050: el primer criterio que separa
define el empate y el resto sigue empatado», «RF-050: sigue el orden configurado, no el de demostración»,
«RF-050: el enfrentamiento directo separa a Alfa y Beta; Zeta no empató en puntos», «DEC-27: un triple empate
total no lo define ningún criterio»), `TablaPosicionesIT` («RF-050: el enfrentamiento directo separa a Alfa y
Beta y lo dice; Zeta no empató en puntos»), `PantallaTablaPosiciones.test.tsx` («H-18 criterio 2 · RF-050 ·
DEC-270: el criterio que definió el empate se ve en la fila y su tooltip lo explica»).

### CA-4 · El indicador calculado se distingue del dato oficial (RF-055) — **Aprobado**

> Los indicadores calculados se distinguen del dato oficial.

**Pasos**

1. A · Presidente, T1 · Grupo A: revisar el resumen de parámetros y la última columna de la tabla.
2. T1 · Grupo B: revisar la efectividad de Omega y Sigma.
3. T2 · Grupo A: revisar el resumen de parámetros.

**Resultado esperado**

- T1: insignia **«No oficial»** junto a «Parámetros versión 1» (los parámetros son de demostración, DEC-72).
- La efectividad va en su **propia columna**, separada por un borde y con otro fondo, rotulada «Calculado» sobre
  «Efect.» (título «Efectividad: puntos obtenidos entre puntos posibles»): Zorros y Coyotes «77.8 %», Halcones,
  Delfines y Águilas «50.0 %», Búhos «0.0 %». La nota del «Orden de desempate» explica que es un indicador
  calculado y no decide posiciones.
- Omega y Sigma: «—» (sin partidos jugados).
- API: `indicadores.efectividad` 77.8, 77.8, 50.0, 50.0, 50.0 y 0.0 en T1-A; `null` en Omega y Sigma; fuera de
  las cifras oficiales de la fila.
- T2: «Parámetros versión 1» **sin** «No oficial» (`esDemo: false`); efectividad «50.0 %» en los tres.

> En pantalla el rótulo de la columna es «Calculado»; «indicador calculado» aparece en la nota del orden de
> desempate y en el `caption` de la tabla para lectores de pantalla («Tabla de posiciones: dato oficial de
> resultados aprobados y un indicador calculado aparte»).

**Resultado obtenido:** como se esperaba. T1 muestra «No oficial» junto a «Parámetros versión 1». La
efectividad va en la última columna, con otro fondo y el rótulo «Calculado / Efect.»: 77.8 % en Zorros y
Coyotes, 50.0 % en Halcones, Delfines y Águilas, 0.0 % en Búhos y «—» en Omega y Sigma. La API la trae en
`indicadores.efectividad` (77.8, 77.8, 50, 50, 50, 0 y `null`), aparte de las cifras oficiales. T2 muestra
«Parámetros versión 1» **sin** «No oficial» (`esDemo: false`) y 50.0 % en los tres equipos. Además, el portal
(CA-3, paso 8) rotula la tabla como indicador calculado: «La tabla y las estadísticas son indicadores
calculados. El resultado del partido es el dato oficial…».

**Evidencia** · [`CA4-no-oficial-efectividad.png`](evidencias/H-18/CA4-no-oficial-efectividad.png) · [`CA4-t2-parametros-oficiales.png`](evidencias/H-18/CA4-t2-parametros-oficiales.png) ·
[`respuestas-api.txt`](evidencias/H-18/respuestas-api.txt) §CA-1 y §CA-2 (mismas respuestas).

**Pruebas automáticas relacionadas** · `TablaPosicionesServiceTest` («RF-055: la efectividad es un indicador
calculado aparte, nulo sin partidos»), `PantallaTablaPosiciones.test.tsx` («H-18 criterio 4 · RF-055: la
efectividad va en una columna aparte rotulada «Calculado»; sin partidos, «—»», «DEC-72: los parámetros de
demostración se rotulan «No oficial» con su versión»).

### V-1 · El Programador ve el empate pero no registra el sorteo (VAL-015) — **Aprobado**

> Dado una cuenta con permiso de consulta pero sin `partidos.sorteo:REGISTRAR`, cuando abre un grupo con un
> empate pendiente, entonces lo ve sin poder resolverlo.

**Pasos**

1. B · Programador: **Partidos → Tabla de posiciones**, T1 · Grupo B.
2. `fetch` `POST /api/v1/grupos/b1800005-…-0002/sorteos` con `{ equipos: [Beta, Zeta, Alfa], motivo: "Sorteo
   con moneda ante los delegados (prueba H-18.3)" }`.
3. `fetch` `GET` de la misma tabla; base: `SELECT count(*) FROM siglim.sorteos_desempate`.

**Resultado esperado**

- La misma tabla que ve el Presidente: Alfa, Beta y Zeta en el 1.º con «Empate»; Omega y Sigma en el 4.º sin
  «Empate».
- El aviso «Un empate sigue después de todos los criterios» con «El orden se define con el sorteo que registra
  la Presidencia.» y «1.º lugar: Alfa, Beta, Zeta», **sin** el botón **Registrar sorteo**.
- `POST`: `403`, `codigo` `VAL-015`, «Tu cuenta no tiene el permiso necesario para esta operación.» (el permiso
  se revisa antes que los datos).
- La tabla no cambia (`empatesPendientes` sigue con los tres) y `sorteos_desempate` sigue en 0 filas.

**Resultado obtenido:** como se esperaba. La sesión B ve la misma tabla, con Alfa, Beta y Zeta en el 1.º
con «Empate», Omega y Sigma en el 4.º sin «Empate», y el aviso «Un empate sigue después de todos los
criterios» / «El orden se define con el sorteo que registra la Presidencia.» / «1.º lugar: Alfa, Beta, Zeta»
**sin** el botón «Registrar sorteo». El `POST` respondió `403 VAL-015` «Tu cuenta no tiene el permiso
necesario para esta operación.» y el `GET` posterior trae la tabla sin cambios (`empatesPendientes` con los tres
equipos y `ordenSorteo: null` en todas las filas). La auditoría final tiene un solo evento, el de CA-3
(`base-de-datos.txt` §CA-3).

**Evidencia** · [`V1-programador-sin-boton.png`](evidencias/H-18/V1-programador-sin-boton.png) · [`V1-programador-403.png`](evidencias/H-18/V1-programador-403.png) ·
[`respuestas-api.txt`](evidencias/H-18/respuestas-api.txt) §V-1.

**Pruebas automáticas relacionadas** · `TablaPosicionesIT` («VAL-015: el Programador consulta la tabla pero no
registra el sorteo»), `TablaPosicionesServiceTest` («VAL-015: sin partidos.sorteo:REGISTRAR no lee ni
escribe»), `TablaPosicionesControllerTest` («RNF-003: seguridad de POST /api/v1/grupos/{id}/sorteos»),
`PantallaTablaPosiciones.test.tsx` («DEC-27: el empate pendiente se marca en sus filas; sin
partidos.sorteo:REGISTRAR no hay botón»).

### V-3 · Sin «Sorteo» entre los criterios no se registra (RF-050) — **Aprobado**

> Dado un empate que persiste en una temporada cuyos criterios no incluyen el sorteo, cuando el Presidente lo
> consulta o intenta sortearlo, entonces no se ofrece y se rechaza.

**Pasos**

1. A · Presidente: Temporada «Temporada prueba H-18 sin sorteo», Grupo A.
2. `fetch` `POST /api/v1/grupos/b1800005-…-0003/sorteos` con `{ equipos: [Rayos, Truenos, Centellas], motivo:
   "Sorteo con moneda ante los delegados (prueba H-18.3)" }`.
3. Base: `sorteos_desempate` y `auditoria` con `accion = 'REGISTRAR_SORTEO'`.

**Resultado esperado**

- Aviso «Un empate sigue después de todos los criterios» con «Los criterios vigentes no incluyen el sorteo: los
  equipos comparten el lugar.» y «1.º lugar: Centellas, Rayos, Truenos», **sin** botón, aunque la cuenta tiene
  el permiso.
- `POST`: `409`, `codigo` `RF-050`, «Los criterios de desempate vigentes de la temporada no incluyen el sorteo:
  registrarlo no cambiaría la tabla. Agrega el sorteo como último criterio en los parámetros de la temporada.».
- 0 filas en `sorteos_desempate`; ningún `REGISTRAR_SORTEO`.

**Resultado obtenido:** como se esperaba. Aviso «Un empate sigue después de todos los criterios» con «Los
criterios vigentes no incluyen el sorteo: los equipos comparten el lugar.» y «1.º lugar: Centellas, Rayos,
Truenos», sin botón aunque la sesión es del Presidente. El `POST` respondió `409 RF-050` con el mensaje
esperado. Sin filas de sorteo para T2 ni `REGISTRAR_SORTEO` de este grupo (`base-de-datos.txt` §CA-3).

**Evidencia** · [`V3-t2-sin-boton-409.png`](evidencias/H-18/V3-t2-sin-boton-409.png) · [`respuestas-api.txt`](evidencias/H-18/respuestas-api.txt) §V-3.

**Pruebas automáticas relacionadas** · `TablaPosicionesServiceTest` («RF-050: si los criterios vigentes no
incluyen el sorteo responde 409 sin escribir»), `PantallaTablaPosiciones.test.tsx` («RF-050: si los criterios
vigentes no incluyen el sorteo, lo explica y no ofrece el botón»).

### V-2a · El sorteo debe incluir a todo el empate (VAL-011) — **Aprobado**

> Dado un triple empate pendiente, cuando se intenta sortear solo a una parte, entonces se rechaza y se indica
> cuál es el empate completo.

**Pasos**

1. A · Presidente: `fetch` `POST /api/v1/grupos/b1800005-…-0002/sorteos` con `{ equipos: [Beta, Zeta],
   motivo: "Sorteo con moneda ante los delegados (prueba H-18.3)" }`.
2. Igual con `{ equipos: [Omega, Sigma], … }` (comparten el 4.º, pero sin partidos jugados).
3. Base: `sorteos_desempate`.

**Resultado esperado**

- Paso 1: `409`, `codigo` `VAL-011`, «Esos equipos no forman un empate que siga después de todos los criterios
  de desempate. Indica todos los equipos de uno de los empates pendientes de la tabla.», con la extensión
  `empatesPendientes` = `[{ posicion: 1, equipos: [Alfa, Beta, Zeta] }]`.
- Paso 2: el mismo `409 VAL-011`: Omega y Sigma no forman un empate pendiente porque no han jugado
  **[PROPUESTA]**.
- 0 filas en `sorteos_desempate`.

**Resultado obtenido:** como se esperaba. `[Beta, Zeta]` → `409 VAL-011` con el mensaje esperado y la
extensión `empatesPendientes: [{ posicion: 1, equipos: [Alfa, Beta, Zeta] }]`. `[Omega, Sigma]` → el mismo
`409 VAL-011` con la misma extensión: no los trata como empate pendiente porque no han jugado. No se guardó
nada (la tabla de CA-3 seguía sin sorteo y el único sorteo registrado es el de CA-3).

**Evidencia** · [`V2a-sorteo-parcial-409.png`](evidencias/H-18/V2a-sorteo-parcial-409.png) · [`respuestas-api.txt`](evidencias/H-18/respuestas-api.txt)
§V-2a.

**Pruebas automáticas relacionadas** · `TablaPosicionesIT` («VAL-011: sortear solo una parte del empate
responde 409 y no guarda nada»), `TablaPosicionesServiceTest` («VAL-011: solo una parte del empate, o equipos
sin empate, responde 409 sin escribir», «VAL-011: el empate persistente de equipos que ya jugaron es un empate
pendiente; sin partidos no»), `TablaPosicionesControllerTest` («VAL-011: equipos que no forman un empate
pendiente responden 409 con los empates pendientes»).

### V-4 · Motivo corto y equipo repetido (RN-021, VALIDACION) — **Aprobado**

> Dado el modal o la API del sorteo, cuando el motivo es demasiado corto o un equipo se repite, entonces se
> rechaza sin registrar nada.

**Pasos**

1. A · Presidente, T1 · Grupo B: **Registrar sorteo** → en el modal escribir «corto» (5 caracteres) en
   **Motivo** → **Registrar sorteo**.
2. **Cancelar** el modal.
3. `fetch` `POST /api/v1/grupos/b1800005-…-0002/sorteos` con `{ equipos: [Beta, Beta, Zeta], motivo: "Sorteo
   con moneda ante los delegados (prueba H-18.3)" }`.
4. `fetch` el mismo `POST` con `{ equipos: [Beta, Zeta, Alfa], motivo: "corto" }`.
5. Base: `sorteos_desempate`.

**Resultado esperado**

- Paso 1: el modal no envía nada y muestra en el campo, con `role="alert"` y el borde de error, «Escribe el motivo
  con al menos 10 caracteres: queda en la auditoría.»; el contador dice «5/500». El modal sigue abierto.
- Paso 3: `400`, `codigo` `VALIDACION`, «Cada equipo aparece una sola vez en el orden del sorteo.».
- Paso 4: `400`, `codigo` `RN-021`, «Explica el motivo del sorteo con 10 a 500 caracteres: queda en la
  auditoría.».
- 0 filas en `sorteos_desempate`.

**Resultado obtenido:** como se esperaba. En el modal, con «corto» el campo **Motivo** se marcó con borde
rojo y el mensaje «Escribe el motivo con al menos 10 caracteres: queda en la auditoría.», el contador dijo
«5/500» y el modal siguió abierto sin enviar nada; luego se canceló. Por la API, `[Beta, Beta, Zeta]` →
`400 VALIDACION` «Cada equipo aparece una sola vez en el orden del sorteo.» y el motivo «corto» → `400 RN-021`
«Explica el motivo del sorteo con 10 a 500 caracteres: queda en la auditoría.». No se guardó nada.

**Evidencia** · [`V4-motivo-corto.png`](evidencias/H-18/V4-motivo-corto.png) · [`V4-equipo-repetido-400.png`](evidencias/H-18/V4-equipo-repetido-400.png) ·
[`respuestas-api.txt`](evidencias/H-18/respuestas-api.txt) §V-4.

**Pruebas automáticas relacionadas** · `TablaPosicionesServiceTest` («RN-021: sin motivo suficiente responde
400 antes de leer el grupo», «Equipos vacíos, uno solo, nulos o repetidos responden 400 VALIDACION»),
`TablaPosicionesControllerTest` («Un identificador de equipo mal formado responde 400 sin llegar al
servicio»), `PantallaTablaPosiciones.test.tsx` («RN-021: un 400 del motivo se muestra en el campo y el modal
sigue abierto»).

### CA-3 · El Presidente registra el sorteo y la tabla lo aplica (DEC-27, VAL-011) — **Aprobado**

> Dado un empate persistente, cuando se registra el sorteo, entonces la tabla lo aplica.

**Pasos**

1. A · Presidente, T1 · Grupo B: revisar el aviso de empate y las filas de Omega y Sigma.
2. **Registrar sorteo** (botón «Registrar sorteo del 1.º lugar»). Revisar el modal.
3. Ordenar **Beta, Zeta, Alfa**: **Subir** a Beta (Beta, Alfa, Zeta) y **Bajar** a Alfa (Beta, Zeta, Alfa).
4. Motivo: «Sorteo con moneda ante los delegados de Alfa, Beta y Zeta (prueba H-18.3)» → **Registrar sorteo**.
5. Revisar el aviso, la tabla y que el aviso de empate ya no está. Recargar la página.
6. `fetch` `GET /api/v1/grupos/b1800005-…-0002/tabla`.
7. Auditoría: **Administración → Auditoría** (F-14, `/app/administracion/auditoria`) filtrando por la acción
   `REGISTRAR_SORTEO` o, si no, por SQL; y `SELECT * FROM siglim.sorteos_desempate`.
8. Opcional: B sin sesión (o cualquier origen), portal `/tabla` → «Temporada prueba H-18», Grupo B.

**Resultado esperado**

- Paso 1: aviso «Un empate sigue después de todos los criterios» con «El orden se define con el sorteo que
  registra la Presidencia.», «1.º lugar: Alfa, Beta, Zeta» y el botón **Registrar sorteo**. Alfa, Beta y Zeta
  con «Empate» y efectividad «50.0 %». Omega y Sigma comparten el **4.º** sin «Empate» y sin aviso: no han
  jugado **[PROPUESTA]**.
- Paso 2: modal «Registrar sorteo del 1.º lugar» con «Estos equipos siguen empatados después de todos los
  criterios de desempate. Ordénalos como salieron del sorteo: el primero queda arriba. La tabla aplicará el orden
  en cuanto lo registres.»; «Resultado del sorteo» con 1 Alfa, 2 Beta, 3 Zeta (el orden de la tabla); **Subir**
  deshabilitado en el primero y **Bajar** en el último.
- Paso 3: la lista queda 1 Beta, 2 Zeta, 3 Alfa.
- Paso 4: el modal se cierra y aparece el aviso (`role="status"`) «Sorteo registrado. La tabla ya aplica el nuevo
  orden.». El `POST` responde `201` con `Location: /api/v1/grupos/b1800005-…-0002/tabla` y la tabla resuelta.
- Paso 5: **1 Beta, 2 Zeta, 3 Alfa**, cada uno con la insignia «Sorteo» y sin «Empate»; 4 Omega y 4 Sigma. El
  aviso de empate desaparece. Tras recargar, el mismo orden (no depende de la caché).
- Paso 6: `200`; Beta `posicion 1, ordenSorteo 1`, Zeta `2, 2`, Alfa `3, 3`, los tres con `definidoPor:
  "SORTEO"`; Omega y Sigma `posicion 4`, `ordenSorteo null`; `empatesPendientes: []`.
- Paso 7: 3 filas en `sorteos_desempate` (Beta 1, Zeta 2, Alfa 3) con `registrado_por` = perfil del Presidente
  (`b1800001-…-0001`). Un evento `REGISTRAR_SORTEO`, módulo M-08, entidad `sorteos_desempate`, `entidad_id` = el
  grupo, perfil «Presidente Lio», con el motivo del paso 4 y detalle `{ posicion: 1, equipos: [Beta, Zeta, Alfa],
  versionParametros: 1 }`.
- Paso 8 (opcional): el portal muestra el Grupo B en el mismo orden Beta, Zeta, Alfa.

**Resultado obtenido:** como se esperaba.

- Paso 1: el aviso de empate con «1.º lugar: Alfa, Beta, Zeta» y el botón **Registrar sorteo**; Alfa, Beta y
  Zeta con «Empate» y 50.0 %; Omega y Sigma en el 4.º sin «Empate» ni aviso.
- Pasos 2 y 3: el modal «Registrar sorteo del 1.º lugar» con el texto esperado y la lista 1 Alfa, 2 Beta, 3 Zeta
  (Subir deshabilitado en el primero, Bajar en el último). Con **Subir** en Beta y **Bajar** en Alfa quedó
  1 Beta, 2 Zeta, 3 Alfa.
- Paso 4: con el motivo (73/500) y **Registrar sorteo**, el modal se cerró y apareció «Sorteo registrado. La
  tabla ya aplica el nuevo orden.». El navegador registró el `POST …/grupos/b1800005-…-0002/sorteos` con
  respuesta `201`.
- Paso 5: **1 Beta, 2 Zeta, 3 Alfa**, cada uno con «Sorteo» y sin «Empate»; 4 Omega y 4 Sigma; el aviso de
  empate desapareció. Tras recargar, el mismo orden.
- Paso 6: `GET` `200`: Beta `1/1`, Zeta `2/2`, Alfa `3/3` (`posicion`/`ordenSorteo`), los tres con
  `definidoPor: "SORTEO"`; Omega y Sigma en 4 con `ordenSorteo: null`; `empatesPendientes: []`.
- Paso 7: F-14 muestra **1 evento**: 02 dic 2026, 14:47:08, «Presidente Lio», M-08, `REGISTRAR_SORTEO`,
  entidad `sorteos_desempate` con id el Grupo B, el motivo del paso 4 y detalle `equipos` [Beta, Zeta, Alfa]
  (sus ids), `posicion` 1 y `versionParametros` 1. Que sea el único evento confirma que ninguno de los
  rechazos (V-1, V-2a, V-3, V-4) escribió en la auditoría. Las filas de `sorteos_desempate` van en
  `base-de-datos.txt` §CA-3.
- Paso 8: el portal `/tabla` (sin sesión) muestra «Libre (prueba H-18) · Grupo B» con 1 Beta, 2 Zeta, 3 Alfa,
  4 Omega y 4 Sigma, y «No oficial». Ver la observación O-1 sobre la insignia «Empate» de Omega y Sigma.

**Evidencia** · [`CA3-aviso-empate-grupo-b.png`](evidencias/H-18/CA3-aviso-empate-grupo-b.png) · [`CA3-modal-inicial.png`](evidencias/H-18/CA3-modal-inicial.png) · [`CA3-modal-orden.png`](evidencias/H-18/CA3-modal-orden.png) · [`CA3-tabla-con-sorteo.png`](evidencias/H-18/CA3-tabla-con-sorteo.png) · [`CA3-tabla-tras-recargar.png`](evidencias/H-18/CA3-tabla-tras-recargar.png) ·
[`CA3-auditoria.png`](evidencias/H-18/CA3-auditoria.png) · [`CA3-portal-tabla.png`](evidencias/H-18/CA3-portal-tabla.png) ·
[`respuestas-api.txt`](evidencias/H-18/respuestas-api.txt) §CA-3 ·
[`base-de-datos.txt`](evidencias/H-18/base-de-datos.txt) §CA-3.

**Pruebas automáticas relacionadas** · `TablaPosicionesIT` («DEC-27: el triple empate total comparte la
posición 1 y queda como empate pendiente», «DEC-27: el sorteo del Presidente decide el triple empate, se guarda
con su autor y se audita»), `TablaPosicionesServiceTest` («DEC-27: el sorteo guarda el orden tras el último
lugar usado, audita con motivo y responde la tabla»), `TablaPosicionesControllerTest` («DEC-27: POST
/grupos/{id}/sorteos responde 201 con la tabla resuelta»), `DefinicionDesempatesTest` («DEC-27: el sorteo
registrado define el triple empate»), `PantallaTablaPosiciones.test.tsx` («H-18 criterio 3 · DEC-271: el
Presidente ordena el sorteo, envía todos los equipos con el motivo y la tabla lo aplica»), `prueba_tabla.sql`
(«DEC-27: el sorteo registrado decide el triple empate»).

### V-2b · Un empate ya sorteado no se vuelve a sortear (VAL-011) — **Aprobado**

**Pasos**

1. A · Presidente: repetir el `POST` de CA-3 (`{ equipos: [Beta, Zeta, Alfa], motivo: … }`).
2. Base: `sorteos_desempate` y `REGISTRAR_SORTEO`.

**Resultado esperado**

- `409`, `codigo` `VAL-011`, el mismo mensaje de V-2a, con `empatesPendientes: []`. En la pantalla no se puede
  intentar: ya no hay aviso ni botón.
- Siguen 3 filas en `sorteos_desempate` (sin cambios) y un solo `REGISTRAR_SORTEO`.

**Resultado obtenido:** como se esperaba. El `POST` repetido respondió `409 VAL-011` con el mismo mensaje y
`empatesPendientes: []`; en la pantalla ya no había aviso ni botón. La auditoría sigue con un solo
`REGISTRAR_SORTEO` (F-14 y `base-de-datos.txt` §CA-3).

**Evidencia** · [`V2b-sorteo-repetido-409.png`](evidencias/H-18/V2b-sorteo-repetido-409.png) · [`respuestas-api.txt`](evidencias/H-18/respuestas-api.txt)
§V-2b.

**Pruebas automáticas relacionadas** · `TablaPosicionesServiceTest` («VAL-011: solo una parte del empate, o
equipos sin empate, responde 409 sin escribir»), `PantallaTablaPosiciones.test.tsx` («VAL-011: si el empate ya
cambió (409), cierra el modal, explica la causa y vuelve a pedir la tabla»).

## 4. Fuera de alcance

- **Menos expulsiones.** Separar un empate por expulsiones exige cédulas aprobadas con tarjetas rojas, es decir,
  el flujo completo de la cédula; en esta base todos los equipos tienen 0 expulsiones y el criterio no separa a
  nadie. Lo cubre `DefinicionDesempatesTest` («RF-050: sigue el orden configurado, no el de demostración»,
  con Menos expulsiones antes que Diferencia de goles y expulsiones distintas), y la columna «Exp» de la tabla
  sale de `calcular_tabla()`.
- **`401` y `404`.** Sin sesión (`401`), un grupo inexistente, de otra liga o fuera de ámbito (`404`) los cubre el
  arnés automático: `TablaPosicionesControllerTest` («RNF-003: seguridad de GET /api/v1/grupos/{id}/tabla» y «…
  POST …/sorteos»), `TablaPosicionesServiceTest` («VAL-024: un grupo fuera de ámbito responde 404, igual que uno
  inexistente», «VAL-024: un grupo de otra liga o inexistente responde 404 al sortear») y `TablaPosicionesIT`
  («VAL-024: la Directiva ve la tabla del grupo de su club y no la de otro grupo (404)»).
- **Histórico por jornada (B-16).** La foto de la tabla al cerrar una jornada se guarda al aprobar la última
  cédula; los partidos de esta base no pasaron por cédulas, así que la pestaña «Histórico por jornada» queda
  vacía. Es de otra historia (B-16) y tiene su propia prueba.

## 5. Pruebas automáticas

Ejecutadas el 2026-12-02 sobre la rama `test/m08-h18-tabla` (`develop` en `aadf099`, sin cambios de código),
con Docker Desktop encendido (los `*IT` no se omiten):

| Suite | Comando | Resultado |
| --- | --- | --- |
| Backend, unitarias | `cd backend && ./mvnw verify -Dtest='TablaPosiciones*Test,DefinicionDesempatesTest' -Dit.test=TablaPosicionesIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` | **32 de 32** (`DefinicionDesempatesTest` 5, `TablaPosicionesControllerTest` 14, `TablaPosicionesServiceTest` 13), 0 fallos, 0 omitidas |
| Backend, integración | (mismo comando) | **6 de 6** en `TablaPosicionesIT`, 0 omitidas · `BUILD SUCCESS` |
| Frontend | `cd frontend && npx vitest run src/features/partidos/tabla` | **18 de 18** en `PantallaTablaPosiciones.test.tsx` |
| Esquema | `supabase/pruebas/ejecutar.sh` en un contenedor `postgres:17` desechable (no en `siglim-h18`) | «Pruebas del esquema completadas sin errores.», incluidas las 3 comprobaciones DEC-27 de `prueba_tabla.sql` |

## 6. Defectos y observaciones

**Defectos:** ninguno.

| Id | Observación | Prioridad |
| --- | --- | --- |
| O-1 | Criterio distinto para la insignia «Empate» entre la tabla interna y el portal. F-29 la pone solo a los equipos de un empate pendiente (Alfa, Beta y Zeta antes del sorteo; no a Omega y Sigma, que comparten el 4.º sin haber jugado). El portal (H-19.2) la pone a toda posición repetida, así que tras el sorteo muestra «Empate» en Omega y Sigma ([`CA3-portal-tabla.png`](evidencias/H-18/CA3-portal-tabla.png)). Las dos son correctas (comparten el 4.º), pero un mismo grupo se rotula distinto. Sugerencia: unificar el criterio en una tarea aparte, si el equipo lo considera. | Baja |
| O-2 | Las consultas a la API se hicieron con `fetch` desde la página y se mostraron en un panel superpuesto solo para la captura (§1); el `POST` de CA-3 sí lo hizo la pantalla y su `201` lo registró el navegador. | Informativa |
| O-3 | El backend arrancó primero contra el compartido (variables no aplicadas) y se detectó con la primera lectura, antes de escribir; ver E-0. Conviene que el `LEEME.md` de futuras pruebas locales pida verificar la URL de Hikari en el arranque. | Informativa |

## 7. Conclusión

**Aprobado.** Con empates reales en una base local, la tabla interna (F-29) y su API cumplen los cuatro
criterios de H-18: las cifras coinciden con la tabla calculada a mano (CA-1); diferencia de goles, goles a
favor y enfrentamiento directo deciden los empates en el orden configurado, cada fila dice qué criterio la
separó y el nombre nunca decide (CA-2); el Presidente resolvió por sorteo un triple empate total y la tabla, la
API, la auditoría y el portal aplican el orden registrado (CA-3); y la efectividad va aparte como indicador
calculado, con «No oficial» solo en los parámetros de demostración (CA-4). Las reglas del sorteo se sostienen:
sin permiso `403 VAL-015`, sin «Sorteo» en los criterios `409 RF-050`, empate incompleto, sin partidos o ya
sorteado `409 VAL-011`, y motivo o equipos inválidos `400`, sin escribir nada en ninguno de esos casos.

Con esta prueba SCRUM-318 queda lista para «Finalizado» y H-18 (SCRUM-195) puede cerrarse.
