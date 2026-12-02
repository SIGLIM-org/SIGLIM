# Prueba de aceptación · B-17 Calcular y publicar estadísticas de jugador con consentimiento

| Campo | Valor |
| --- | --- |
| Historia | B-17 · subtarea B-17.3 · Sin sprint · Could · Low · 3 SP |
| Requisitos | RF-054, RF-145, UI-013, RNF-012, VAL-015, DEC-272, DEC-273, DEC-285 |
| Pantallas | B-01: pestaña «Jugadores» de `/app/partidos/tabla` (interna) y de `/tabla` (portal) |
| Versión probada | `develop` en `2b18dfa` (incluye B-17.1 #243 y B-17.2 #249) más las dos correcciones de esta rama (§4) |
| Fecha | 2026-12-02 |
| Ejecutó | Un agente de IA (Claude), a petición de Israel; manejó el navegador y la API con cuentas locales de prueba |
| Resultado global | **Aprobado** (5 de 5 criterios; los dos defectos encontrados se corrigieron en esta rama) |

Terminado cuando: evidencia con un jugador **con** consentimiento y otro **sin** él. La prueba usa
siete jugadores del mismo grupo y cubre cuatro situaciones de consentimiento: con `DIFUSION`
vigente, solo con `REGISTRO_DEPORTIVO`, con `DIFUSION` revocada y sin consentimiento.

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | PostgreSQL 17 local en Docker (`postgres:17-alpine`), con `supabase/pruebas/mock_supabase.sql` y todas las migraciones de la rama |
| Autenticación | Simulación local de Supabase Auth (JWKS ES256 e inicio de sesión con contraseña), la misma de H-17.4 |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080` contra la base local |
| Frontend | `npm run dev` en `http://localhost:5173` |
| Navegador | Panel de navegador de la aplicación de escritorio de Claude, vista emulada de 1280 × 900 y de 375 × 812 (móvil) |

No se usó el proyecto compartido de Supabase: la prueba necesita jugadores con y sin consentimiento,
cédulas aprobadas con eventos y una revocación, y no se quiso dejar esos datos ahí.

## 2. Cuentas y datos de prueba

Las cuentas se identifican por su rol; sus correos y contraseñas no se publican en el repositorio.

| Cuenta | Rol y ámbito | Para qué |
| --- | --- | --- |
| **Secretario** | `SECRETARIO` · LIGA | Registra los consentimientos (`seguridad.consentimiento:REGISTRAR`); **sin** `partidos.partido:CONSULTAR` |
| **Capturista** | `CAPTURISTA` · LIGA | Captura las cédulas de P1 y P3 |
| **Árbitra** | `ARBITRO` · PROPIO | Aprueba las dos cédulas |
| **Presidente** | `PRESIDENTE` · LIGA | Consulta interna (`partidos.partido:CONSULTAR` y `temporadas.temporada:CONSULTAR`) |

Datos ficticios (semilla de H-17.4 ampliada): temporada `ACTIVA` «Temporada prueba B-17», categoría
«Libre (prueba B-17)», grupo A con Halcones, Toros, Pumas y Lobos. Las cédulas se capturaron,
enviaron y aprobaron por la API ([`respuestas-api.txt`](evidencias/B-17/respuestas-api.txt) §0):

| Partido | Marcador | Eventos |
| --- | --- | --- |
| P1 Halcones vs Toros | 5-1 | Ana Halcón Prueba 2 goles; Beto Halcón 1 gol y amarilla; Ana Halcón **Segunda** 1 gol; Carlos Toro 1 gol; Daniel Toro roja y autogol |
| P3 Halcones vs Pumas | 1-0 | Ana Halcón Prueba 1 gol; Emilio Puma amarilla; Fabián Puma alineado sin eventos |

| Jugador | Consentimiento | ¿Debe salir en el portal? |
| --- | --- | --- |
| Ana Halcón Prueba | `REGISTRO_DEPORTIVO` y `DIFUSION` | Sí |
| Ana Halcón Segunda (homónima, mismo equipo) | `REGISTRO_DEPORTIVO` y `DIFUSION` | Sí |
| Beto Halcón Prueba | Solo `REGISTRO_DEPORTIVO` | No |
| Carlos Toro Prueba | `DIFUSION`, **revocado** | No |
| Daniel Toro, Emilio Puma y Fabián Puma | Ninguno | No (Daniel, hasta CA-5) |

La aplicación no tiene un flujo para revocar un consentimiento, así que la revocación de Carlos se
hizo con SQL ([`base-de-datos.txt`](evidencias/B-17/base-de-datos.txt)).

## 3. Escenarios

### CA-1 · La consulta interna muestra a todos los jugadores (RF-054, DEC-272) — **Aprobado**

**Pasos**

1. Entrar como **Presidente** y abrir *Partidos → Tabla de posiciones*; elegir el grupo A.
2. Abrir la pestaña **Jugadores**.
3. Pedir por la API la segunda página de 5 en 5.

**Resultado esperado**

- La consulta interna no depende del consentimiento: aparecen todos los jugadores alineados en cédulas aprobadas.
- Las cifras coinciden con los eventos de las cédulas; los autogoles no suman al goleo.

**Resultado obtenido**

- La pestaña muestra **7 jugadores**, ordenados por goles y partidos: Ana Halcón Prueba (PJ 2, G 3), Ana Halcón Segunda (2, 1), Beto Halcón (1, 1, TA 1), Carlos Toro (1, 1), Daniel Toro (1, 0, AG 1, TR 1), Emilio Puma (1, 0, TA 1) y Fabián Puma (1, 0).
- Las cifras son iguales a las de `v_estadisticas_jugador` y a los eventos de la base.
- La API responde `totalElementos: 7`; con `pagina=1&tamano=5` trae los 2 últimos y `totalPaginas: 2`.

**Evidencia** · [`CA1-interna-jugadores.png`](evidencias/B-17/CA1-interna-jugadores.png), [`respuestas-api.txt`](evidencias/B-17/respuestas-api.txt) (CA-1 y CA-1b), [`base-de-datos.txt`](evidencias/B-17/base-de-datos.txt)

**Pruebas automáticas relacionadas** · `EstadisticasJugadorIT`, `EstadisticasJugadorServiceTest.listaConAmbito`, `SeccionEstadisticasJugador.test.tsx`

### CA-2 · El portal solo muestra a quien autorizó la difusión (RF-145, DEC-273) — **Aprobado**

**Pasos**

1. Sin sesión, abrir `/tabla?grupo=<grupo A>` y la pestaña **Jugadores**.
2. Repetir en la vista móvil (375 px).
3. Consultar `GET /publico/grupos/{id}/estadisticas-jugador` sin token.

**Resultado esperado**

- Solo aparecen los jugadores con un consentimiento **no revocado** que incluye `DIFUSION`.
- Quien no lo dio no aparece, ni siquiera sin nombre, y la pantalla lo avisa.

**Resultado obtenido**

- Aparecen **2 filas**: las dos Ana Halcón de Halcones (G 3 y G 1). No aparecen Beto (sin `DIFUSION`), Carlos (revocado) ni Daniel, Emilio o Fabián (sin consentimiento).
- Arriba de la tabla se lee «Solo se muestran los jugadores que autorizaron la difusión de sus datos personales…».
- En 375 px la tabla muestra Jugador, PJ y G, con el equipo bajo el nombre; la página no se desborda (`scrollWidth` 375).
- La API responde `200` con `Cache-Control: max-age=60, public` y las mismas 2 filas; la vista consultada con el rol `siglim_publico` da lo mismo.
- Las dos homónimas se dibujan como filas distintas y la consola no muestra avisos de claves repetidas (ver D-2).

**Evidencia** · [`CA2-portal-jugadores.png`](evidencias/B-17/CA2-portal-jugadores.png), [`CA2-portal-jugadores-375px.png`](evidencias/B-17/CA2-portal-jugadores-375px.png), [`respuestas-api.txt`](evidencias/B-17/respuestas-api.txt) (CA-2), [`base-de-datos.txt`](evidencias/B-17/base-de-datos.txt)

**Pruebas automáticas relacionadas** · `EstadisticasJugadorIT` («el portal solo publica a quien dio consentimiento de difusión…»), `PortalControllerTest`, `PortalTabla.test.tsx` («la pestaña Jugadores pide el goleo…», «dos homónimos del mismo equipo…»), prueba SQL de equivalencia en `supabase/pruebas/prueba_portal.sql`

### CA-3 · El portal no expone datos personales (RNF-012) — **Aprobado**

**Pasos**

1. Revisar los campos de cada jugador en la respuesta pública.
2. Buscar en la respuesta una CURP, el segundo apellido y los identificadores de la persona o del registro.

**Resultado esperado** · Solo nombre y primer apellido, equipo y cifras.

**Resultado obtenido**

- Campos por jugador: `jugador`, `equipo`, `partidos`, `goles`, `autogoles`, `tarjetasAmarillas` y `tarjetasRojas`.
- No hay CURP, ni segundo apellido («Prueba» o «Segunda»), ni `registroJugadorId` o `personaId`.
- Por eso las dos Ana Halcón no se distinguen en el portal; es el comportamiento acordado en DEC-273.

**Evidencia** · [`respuestas-api.txt`](evidencias/B-17/respuestas-api.txt) (CA-3)

**Pruebas automáticas relacionadas** · `PortalControllerTest`, `EstadisticasJugadorIT`

### CA-4 · Permisos y grupo inexistente (VAL-015) — **Aprobado**

**Pasos**

1. Como **Secretario** (sin `partidos.partido:CONSULTAR`), pedir la consulta interna por la API.
2. Pedir al portal un grupo que no existe.

**Resultado esperado** · `403 VAL-015` en la consulta interna y `404` en el portal.

**Resultado obtenido** · `403 VAL-015` («Tu cuenta no tiene el permiso necesario para esta operación.») y `404`.

**Evidencia** · [`respuestas-api.txt`](evidencias/B-17/respuestas-api.txt) (CA-4 y CA-4b)

**Pruebas automáticas relacionadas** · `EstadisticasJugadorServiceTest.sinPermiso` y `grupoFueraDeAmbito`, `EstadisticasJugadorControllerTest`

### CA-5 · Otorgar el consentimiento publica al jugador (RF-145) — **Aprobado**

**Pasos**

1. Consultar el portal: Daniel Toro no aparece.
2. Como **Secretario**, registrar el consentimiento de Daniel Toro con `REGISTRO_DEPORTIVO` y `DIFUSION` sobre el aviso vigente.
3. Volver a consultar el portal.

**Resultado esperado** · Daniel aparece con sus cifras y nada más cambia.

**Resultado obtenido**

- El registro responde `201`.
- El portal pasa de 2 a **3 filas**: se agrega «Daniel Toro» de Toros con PJ 1, AG 1 y TR 1. Las dos Ana Halcón siguen igual.
- Daniel sale como «Daniel Toro»: nombre y primer apellido, sin el segundo.

**Evidencia** · [`respuestas-api.txt`](evidencias/B-17/respuestas-api.txt) (§2)

**Pruebas automáticas relacionadas** · `EstadisticasJugadorIT`

## 4. Defectos encontrados

| ID | Severidad | Descripción | Estado |
| --- | --- | --- | --- |
| D-1 | Menor (visual) | En las pestañas «Equipos / Jugadores» (`Pestanas`, B-17.2) aparecía una barra de desplazamiento vertical con flechas a la derecha. El margen `-mb-0.5` de cada pestaña desbordaba 2 px la lista (44 px de contenido en 42 px visibles), y `overflow-x-auto` también activa el desplazamiento vertical. | **Corregido en esta rama.** La línea base ahora es una sombra interior, como en `EstructuraTemporada`; la lista mide 44 de 44 px y ya no muestra la barra. Captura previa: [`D1-barra-vertical-pestanas.png`](evidencias/B-17/D1-barra-vertical-pestanas.png). |
| D-2 | Menor | En el portal, la clave de cada fila era «jugador-equipo», que se repite con dos homónimos del mismo equipo, como las dos Ana Halcón. React puede confundir una fila con otra al actualizar. Lo señaló la revisión del PR #249. | **Corregido en esta rama.** La clave es la posición en la lista (el portal no recibe un identificador del jugador, RNF-012), con una prueba que falla con la clave anterior. |

## 5. Observaciones (no bloquean)

- **O-1.** No hay un flujo para revocar un consentimiento; se hizo con SQL. Cuando exista (solicitud ARCO), conviene repetir el caso de Carlos Toro desde la aplicación.
- **O-2.** El portal responde con `Cache-Control: max-age=60` (DEC-251), y el frontend mantiene la consulta 60 s. Un consentimiento nuevo o revocado puede tardar hasta un minuto en verse en un navegador que ya tenía la página abierta.
- **O-3.** Las tablas de estadísticas interna (`TablaEstadisticasJugador`) y del portal (`EstadisticasJugadores`) repiten la definición de columnas y la vista angosta. La revisión del PR #249 sugirió unirlas en un componente; queda para otro cambio.
- **O-4.** La prueba se hizo en una base local, no en el proyecto compartido. Las migraciones son las mismas de la rama.

## 6. Conclusión

B-17 cumple el «Terminado cuando» de B-17.3:
- Con los mismos partidos, la consulta interna muestra a los 7 jugadores.
- El portal solo muestra a las 2 jugadoras con `DIFUSION` vigente: excluye a quien solo dio `REGISTRO_DEPORTIVO`, a quien lo revocó y a quien no dio consentimiento.
- Al registrar el consentimiento de un jugador, este aparece en el portal.
- El portal no expone CURP, segundo apellido ni identificadores, y los permisos responden como dice DEC-273.

Los dos defectos encontrados (D-1 visual y D-2 de claves con homónimos) se corrigieron en esta misma
rama, con su prueba.
