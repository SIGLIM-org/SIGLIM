# Prueba de aceptación · H-19 Consultar en el portal la programación, los resultados y las tablas publicadas

| Campo | Valor |
| --- | --- |
| Historia | H-19 · subtarea H-19.3 · Sprint 4 (Must, Highest, 3 SP) |
| Requisitos | RF-056, RF-082, RF-083, RF-084, RF-089, VAL-014, RNF-002, RNF-012, UI-020; DEC-246 a DEC-257 |
| Pantallas | F-01 «Programación» (`/`), F-02/F-03 «Resultados oficiales» (`/resultados`) y F-04 «Tabla de posiciones» (`/tabla`) |
| API | `GET /publico/temporada`, `GET /publico/programacion`, `GET /publico/resultados`, `GET /publico/grupos/{id}/tabla` |
| Implementó | Leonardo (H-19.1 #224, H-19.2 #226 y #227) |
| Versión probada | `develop` en `cef58ce` |
| Fecha | 2026-12-01 |
| Ejecutó | Geovani, con un agente de IA en el entorno local |
| Resultado global | **Aprobado** (4 de 4 criterios); una observación de diseño que no bloquea (O-1) |

La corrida valida el portal público de punta a punta sin iniciar sesión. Con jornadas en los tres
estados de publicación, el portal solo muestra las `PUBLICADO`: los partidos de una jornada en
`REVISION` y de una en `BORRADOR` no aparecen ni en la API ni en la pantalla, aunque caen en la semana
consultada. Los resultados aparecen solo cuando la cédula está aprobada, con su marcador y el rótulo
«Por default» cuando aplica; la tabla se calcula a partir de ellos. Los filtros de categoría, grupo y
equipo acotan la programación y los resultados en la API y en la pantalla, y quedan en la URL. A
360 px ninguna de las tres pantallas tiene desplazamiento horizontal, y ninguna respuesta trae datos
personales.

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | PostgreSQL 17 local y efímero (Docker `postgres:17-alpine`, puerto 6553) con la simulación de Supabase ([`mock_supabase.sql`](../../../supabase/pruebas/mock_supabase.sql)) y las 20 migraciones del repositorio (H-19.3 no agrega migración) |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080`, Java 25 y Spring Boot 4.1, con `DB_URL` apuntando a la base local |
| Frontend | Vite en `http://127.0.0.1:5173` (proxy `/api` → `localhost:8080`). `VITE_SUPABASE_URL` apunta a un puerto sin servicio: el portal no inicia sesión ni la necesita |
| Navegador | Panel de navegador del entorno de pruebas con la vista emulada a **360 × 780 px**, con el almacenamiento del origen vacío (sin sesión); capturas de página completa con Chrome sin interfaz a 360 px y perfil temporal |
| Automatización | Backend: 24 pruebas de controlador del portal, 18 de la configuración de seguridad y 8 de integración (`PortalIT`), 0 fallos. Frontend: 7 archivos y 48 pruebas del portal, 0 fallos. Esquema: `ejecutar.sh` sin errores. Detalle en la sección 5 y en [`pruebas-automaticas.txt`](evidencias/H-19/pruebas-automaticas.txt) |

La prueba corrió sobre una **base local efímera**: **no se alteró el proyecto compartido de
Supabase**. La semilla y los guiones de la API viven fuera del repositorio; aquí solo se versionan este
documento y sus evidencias.

## 2. Datos de prueba

No se usan cuentas: todas las consultas son anónimas. La semilla se cargó por SQL como dueño del
esquema (con los triggers apagados para fijar los estados directamente, porque el portal solo lee).
Todos los nombres son ficticios.

- «Temporada prueba H-19» `ACTIVA`, parámetros v1 de demostración.
- Categoría «Libre H-19» con los grupos **A** (Halcones, Toros, Pumas, Lobos) y **B** (Venados,
  Coyotes); categoría «Veteranos H-19» con el grupo **Único** (Halcones Veteranos, Toros Veteranos).
- Un jugador ficticio de Halcones con CURP, nombre, fecha de nacimiento, correo y teléfono, para
  buscar datos personales en las respuestas (CA-4).
- Hoy es martes 1 de diciembre de 2026: la semana del portal va del 30 de noviembre al 6 de diciembre y
  los resultados por defecto, del 25 de noviembre al 1 de diciembre.

| Partido | Jornada (estado) | Fecha | Juego | Estado y cédula | Esperado en el portal |
| --- | --- | --- | --- | --- | --- |
| P1 | A-J1 (`PUBLICADO`) | sáb 28-nov 10:00 | Halcones vs. Toros | `FINALIZADO`, cédula aprobada 2-1 | Resultado 2-1 |
| P2 | A-J1 (`PUBLICADO`) | sáb 28-nov 10:00 | Pumas vs. Lobos | `FINALIZADO`, cédula aprobada 2-0 con Lobos no presentado | Resultado 2-0 «Por default» |
| P3 | B-J1 (`PUBLICADO`) | dom 29-nov 09:00 | Venados vs. Coyotes | `FINALIZADO`, cédula aprobada 1-1 | Resultado 1-1 |
| P4 | Único-J1 (`PUBLICADO`) | dom 29-nov 11:00 | Halcones Vet. vs. Toros Vet. | `EN_CURSO`, cédula `PENDIENTE_VALIDACION` 3-0 | Sin resultado |
| P5 | A-J2 (`PUBLICADO`) | sáb 5-dic 10:00 | Halcones vs. Pumas | `PROGRAMADO` | En la programación |
| P6 | A-J2 (`PUBLICADO`) | sáb 5-dic 10:00 | Toros vs. Lobos | `PROGRAMADO` | En la programación |
| P7 | **A-J3 (`REVISION`)** | dom 6-dic 10:00 | Halcones vs. Lobos | `PROGRAMADO` | **No aparece** |
| P8 | **A-J4 (`BORRADOR`)** | dom 6-dic 10:00 | Toros vs. Pumas | `PROGRAMADO` | **No aparece** |
| P9 | B-J2 (`PUBLICADO`) | sáb 5-dic 12:30 | Coyotes vs. Venados | `PROGRAMADO` | En la programación |
| P10 | Único-J2 (`PUBLICADO`) | dom 6-dic 12:30 | Toros Vet. vs. Halcones Vet. | `PROGRAMADO` | En la programación |

El estado de las jornadas en la base está en [`base-de-datos.txt`](evidencias/H-19/base-de-datos.txt)
(consulta 1).

## 3. Escenarios

### CA-1 · Una jornada en REVISION no aparece en el portal (VAL-014, RF-056)

> Dada una jornada en REVISION, cuando se consulta el portal, entonces no aparece (VAL-014).

**Resultado obtenido** ([respuestas](evidencias/H-19/respuestas-api.txt), CA-1a a CA-1c):

| Consulta | Respuesta |
| --- | --- |
| `GET /publico/programacion` sin filtros | `200`, rango `2026-11-30` a `2026-12-06`, 4 partidos: P5, P6, P9 y P10. P7 (J3 en `REVISION`) y P8 (J4 en `BORRADOR`) no están, aunque caen en la semana |
| La misma con `grupoId` del grupo A | `200` con P5 y P6, ambos de la jornada 2; ni la 3 ni la 4 |
| `v_publica_programacion` como `siglim_publico` | El grupo A solo tiene filas de las jornadas 1 y 2 ([base](evidencias/H-19/base-de-datos.txt), consulta 2) |

En la pantalla a 360 px, «Programación publicada» muestra el sábado 5 de diciembre con 3 partidos y
el domingo 6 con 1 (P10); el domingo no tiene P7 ni P8
([captura](evidencias/H-19/CA1-programacion-semana-360.png)). Con el filtro del equipo Halcones solo
queda Halcones vs. Pumas del sábado: Halcones vs. Lobos (J3) no aparece
([captura](evidencias/H-19/CA3-programacion-equipo-halcones-360.png)).

**Resultado:** ✅ Aprobado.

### CA-2 · Un resultado de cédula aprobada aparece con su marcador y «Por default» si aplica (RF-083, RF-084)

> Dado un resultado de cédula aprobada, cuando se consulta, entonces aparece con su marcador y «Por
> default» si aplica.

**Resultado obtenido** ([respuestas](evidencias/H-19/respuestas-api.txt), CA-2a y CA-2b):

| Consulta | Respuesta |
| --- | --- |
| `GET /publico/resultados` sin filtros | `200`, rango `2026-11-25` a `2026-12-01`, 3 resultados del más reciente al más antiguo: Venados 1-1 Coyotes, Halcones 2-1 Toros y Pumas 2-0 Lobos con `porDefault: true`; los tres con `version: 1`, `corregido: false` y `oficialDesde`. P4 (cédula en validación) no aparece |
| `GET /publico/grupos/{A}/tabla` | `200` con `parametrosDemo: true`: Pumas 3 pts (DG +2), Halcones 3 (DG +1), Toros 0 (DG −1) y Lobos 0 (DG −2), calculada solo con P1 y P2 |

En la pantalla, «Resultados publicados» dice «3 resultados oficiales», agrupados por día, con el
marcador grande y el rótulo «POR DEFAULT» solo en Pumas 2 – 0 Lobos
([captura](evidencias/H-19/CA2-resultados-por-default-360.png)). La tabla del grupo A muestra las
mismas posiciones con el rótulo «NO OFICIAL» de los valores de demostración
([captura](evidencias/H-19/CA2-tabla-grupo-a-360.png)).

**Resultado:** ✅ Aprobado.

### CA-3 · Los filtros de categoría, grupo y equipo ajustan la lista (RF-089)

> Dados los filtros de categoría, grupo y equipo, cuando se aplican, entonces la lista se ajusta
> (RF-089).

**Resultado obtenido en la API** ([respuestas](evidencias/H-19/respuestas-api.txt), CA-3a a CA-3g):

| Filtro | Lista |
| --- | --- |
| Programación · categoría Veteranos | Solo P10 |
| Programación · categoría Libre y grupo B | Solo P9 |
| Programación · equipo Halcones (local o visitante) | Solo P5 (P7 sigue oculto) |
| Resultados · grupo B | Solo Venados 1-1 Coyotes |
| Resultados · equipo Lobos (como visitante) | Solo Pumas 2-0 Lobos, «Por default» |
| Resultados · categoría Veteranos | Vacía: P4 no tiene cédula aprobada |
| Programación · semana anterior (23 a 29 de noviembre) | P1 a P4 con su estado (`FINALIZADO` y `EN_CURSO`) |

**Resultado obtenido en la pantalla** (panel de navegador a 360 px): en «Filtros», la categoría ofrece
Libre H-19 y Veteranos H-19; al elegir Libre, el grupo ofrece A y B y la URL cambia a
`?categoria=…`; al elegir el grupo A, la lista queda en los 2 partidos del sábado y el equipo ofrece
solo Halcones, Lobos, Pumas y Toros; al elegir Halcones, queda 1 partido y la URL lleva
`categoria`, `grupo` y `equipo`. El botón muestra el número de filtros activos y cada uno tiene su
chip para quitarlo ([grupo A](evidencias/H-19/CA3-programacion-grupo-a-360.png),
[Halcones](evidencias/H-19/CA3-programacion-equipo-halcones-360.png),
[Veteranos](evidencias/H-19/CA3-programacion-veteranos-360.png),
[resultados del grupo B](evidencias/H-19/CA3-resultados-grupo-b-360.png)).

**Resultado:** ✅ Aprobado.

### CA-4 · Funciona sin sesión, a 360 px sin desplazamiento horizontal y sin datos personales (RF-056, RNF-012, UI-020)

> El portal funciona sin sesión, a 360 px sin desplazamiento horizontal y no muestra datos personales.

**Resultado obtenido:**

| Comprobación | Resultado |
| --- | --- |
| Sin sesión | Todas las consultas se hicieron sin `Authorization` y con el almacenamiento del navegador vacío. Con `Authorization: Bearer token-invalido` la respuesta es la misma `200`, no `401` (DEC-246; [respuestas](evidencias/H-19/respuestas-api.txt), CA-4a). El encabezado ofrece «Iniciar sesión» y nada más pide cuenta |
| Solo lectura | `POST /publico/resultados` → `405 METODO_NO_PERMITIDO` con `Allow: GET` (CA-4b) |
| Errores | Grupo inexistente → `404 NO_ENCONTRADO`; UUID mal formado → `400 VALIDACION`; rango de 61 días → `400 VALIDACION` con `errores[0].campo: hasta`. Todos con `Cache-Control: no-store`; las respuestas `200`, con `max-age=60, public` (RNF-002, DEC-251) (CA-4c a CA-4e) |
| 360 px | Con la vista a 360 px, `document.documentElement.scrollWidth` es 360 en `/` (también con el panel de filtros abierto y los tres filtros aplicados), en `/resultados` y en `/tabla`, donde además ningún elemento de `main` sobresale del ancho; las capturas de página completa a 360 px tampoco muestran contenido cortado. La tabla de posiciones se reduce a POS, EQUIPO, PJ, DG y PTS ([captura](evidencias/H-19/CA2-tabla-grupo-a-360.png)) |
| Datos personales en la API | En todas las respuestas de la corrida hay 0 coincidencias de la CURP, el nombre, el correo, el teléfono y la fecha de nacimiento del jugador ficticio, de los nombres de los perfiles (capturista, árbitro, programador, presidente) y de las claves `curp`, `correo`, `telefono`, `capturista`, `aprobadaPor` y `origen` (CA-4f) |
| Datos personales en la base | Como `siglim_publico`, leer `personas`, `jornadas` o `cedulas` da `permission denied` ([base](evidencias/H-19/base-de-datos.txt), consulta 3) |

**Resultado:** ✅ Aprobado.

## 4. Resumen

| Escenario | Resultado |
| --- | --- |
| CA-1 Una jornada en REVISION no aparece (VAL-014) | ✅ Aprobado |
| CA-2 Resultado de cédula aprobada con marcador y «Por default» | ✅ Aprobado |
| CA-3 Filtros de categoría, grupo y equipo (RF-089) | ✅ Aprobado |
| CA-4 Sin sesión, 360 px y sin datos personales | ✅ Aprobado |

## 5. Pruebas automáticas relacionadas

| Suite | Comando | Resultado |
| --- | --- | --- |
| Backend unitarias | `./mvnw verify -Dtest=PortalControllerTest,SeguridadConfigTest` | `PortalControllerTest` 24 y `SeguridadConfigTest` 18: 42 pruebas, 0 fallos |
| Backend integración (Testcontainers) | `-Dit.test=PortalIT` | 8 pruebas, 0 fallos |
| Frontend | `npx vitest run src/features/portal` | 7 archivos, 48 pruebas, 0 fallos |
| Esquema | `supabase/pruebas/ejecutar.sh` (incluye `prueba_portal.sql`) | Sin errores |

| Criterio | Pruebas que ya lo cubren |
| --- | --- |
| CA-1 | `PortalIT` «VAL-014: las jornadas en BORRADOR y REVISION no aparecen; la PUBLICADO sí; un CANCELADO tampoco (DEC-248)»; `prueba_portal.sql` «VAL-014, DEC-247: una temporada en CONFIGURACION no aparece»; `PortalProgramacion.test` «H-19.2 · VAL-014: solo pinta lo que devuelve el backend» |
| CA-2 | `PortalIT` «RF-083: resultado vigente con marcador, por default con porDefault y corregido con versión 2 sin la 1» y «RF-084: la tabla de un grupo publicado coincide con calcular_tabla y trae parametrosDemo; si no, 404»; `PortalResultados.test` «H-19.2 · RF-083 · RF-052: «Por default», penales y «Corregido por resolución»» |
| CA-3 | `PortalIT` «RF-089: categoriaId, grupoId y equipoId (como local y como visitante) acotan la lista»; `PortalProgramacion.test` «H-19.2 · RF-089 (criterio 3): los filtros cambian la URL y la petición»; `FiltrosPortal.test` y `filtros.test` |
| CA-4 | `PortalIT` «RNF-012: ninguna respuesta del portal trae curp, correo, telefono, fechaNacimiento ni nombres de personas» y «DEC-246: con un token válido la respuesta es idéntica y corre como siglim_publico; con uno vencido, 200»; `SeguridadConfigTest` y `PortalControllerTest` (`405`, `400`, `404` y `Cache-Control`). El ancho de 360 px solo se comprueba en esta corrida |

## 6. Defectos y observaciones

No se encontraron defectos.

**O-1 · En el celular, las horas de un día no siempre van en orden.** F-01 agrupa los partidos de cada
día por cancha (DEC-255) y en pantallas angostas oculta el encabezado de la cancha, que se ve en cada
tarjeta. El sábado 5 de diciembre se lee 10:00 (Cancha 1), 12:30 (Cancha 1) y 10:00 (Cancha 2)
([captura](evidencias/H-19/CA1-programacion-semana-360.png)). Es el comportamiento diseñado y no
contradice ningún criterio, pero sin el encabezado puede parecer desordenado. Se propone que el equipo
decida si en el celular se muestra el encabezado de la cancha o se ordena por hora.

**O-2 · Semilla con los triggers apagados.** Los estados (jornadas publicadas, cédulas aprobadas,
resultados) se fijaron por SQL, no por el flujo de H-13 y H-17: el portal solo lee y esos flujos ya
tienen su propia prueba de aceptación ([H-13](H-13-publicacion-jornada.md),
[H-17](H-17-oficializacion.md), que además comprobó que el resultado aprobado aparece en el portal).

## 7. Conclusión

H-19 cumple sus cuatro criterios: el portal solo muestra la programación de jornadas `PUBLICADO` (ni
`REVISION` ni `BORRADOR`), publica los resultados de cédulas aprobadas con su marcador y el rótulo
«Por default», calcula la tabla a partir de ellos, acota las listas con los filtros de categoría, grupo
y equipo, y funciona sin sesión, a 360 px sin desplazamiento horizontal y sin datos personales.
**H-19 puede cerrarse.** La observación O-1 no bloquea los criterios.
