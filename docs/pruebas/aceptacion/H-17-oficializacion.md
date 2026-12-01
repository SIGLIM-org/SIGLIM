# Prueba de aceptación · H-17 Validar la cédula y oficializar el resultado

| Campo | Valor |
| --- | --- |
| Historia | H-17 · subtarea H-17.4 · Sprint 4 (Highest, 3 SP) |
| Requisitos | RF-048, RF-056, RF-123, RF-124, RF-125, VAL-009, VAL-021, UI-014, DEC-221 a DEC-228, DEC-231, DEC-235 a DEC-240 |
| Pantallas | F-27 «Validación de la cédula» (`/app/partidos/:partidoId/validacion`) y F-28 «Cédulas por validar» (`/app/cedulas`); portal `/resultados` |
| Implementó | Leonardo (H-17.1 #218, H-17.2 #219 y H-17.3 #220) |
| Versión probada | `develop` en `f015020` |
| Fecha | 2026-11-30 |
| Ejecutó | Israel (prueba cruzada, DEC-50), con un agente de IA en el entorno local |
| Resultado global | **Aprobado** (5 de 5 criterios); un defecto que no bloquea los criterios (D-1) |

La corrida valida de punta a punta la oficialización. La árbitra central designada aprueba una cédula
y en la misma operación el partido pasa a `FINALIZADO`, nace el resultado oficial vigente (versión 1)
y el portal lo publica sin sesión. Una devolución sin observaciones se rechaza; con observaciones la
cédula queda `DEVUELTA` y el Capturista la reabre. Quien capturó no puede aprobar, ni antes ni
después del plazo. La Comisión de Arbitraje no aprueba antes de que venza el plazo; vencido, aprueba
desde F-28 y queda registrada como aprobada por comisión. Ni la API ni la base aceptan otra vía para
crear o cambiar un resultado oficial.

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | PostgreSQL 17 local y efímero (Docker `postgres:17-alpine`, puerto 6543), con la simulación de Supabase ([`mock_supabase.sql`](../../../supabase/pruebas/mock_supabase.sql)) y las 19 migraciones del repositorio (H-17 no agrega migración propia de esta subtarea) |
| Autenticación | Servidor local que simula Supabase Auth: publica el JWKS (ES256) y responde el inicio de sesión con contraseña |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080`, Java 25 y Spring Boot 4.1, con `DB_URL` y `SUPABASE_URL` apuntando a la base y a la autenticación locales |
| Frontend | `npm run dev -- --port 5173` (Vite) con `VITE_SUPABASE_URL` apuntando a la autenticación local |
| Navegador | Panel de navegador del entorno de pruebas, 1280 × 800 px |
| Automatización | Backend: 160 pruebas unitarias y 32 de integración de cédula y plazo, 0 fallos. Frontend: 48 pruebas de cédula (F-26, F-27 y F-28), 0 fallos. Detalle en la sección 5 y en [`pruebas-automaticas.txt`](evidencias/H-17/pruebas-automaticas.txt) |

La prueba corrió sobre una **base local efímera**: **no se alteró el proyecto compartido de
Supabase**. El arnés de autenticación, la semilla y los guiones de la API viven fuera del repositorio.
Aquí solo se versionan este documento y sus evidencias.

## 2. Cuentas y datos de prueba

Las cuentas se identifican por su rol; sus correos son ficticios (dominio `.test`) y sus contraseñas
no se publican.

| Cuenta | Rol y ámbito | Uso en la prueba |
| --- | --- | --- |
| **Capturista de prueba** | Capturista · LIGA | Captura y envía las cuatro cédulas; intenta aprobar (CA-3) y reabre la devuelta (CA-2) |
| **Árbitra de prueba** | Árbitro · PROPIO, central designada de los cuatro partidos (persona ficticia Marta López) | Aprueba P1 (CA-1) y devuelve P2 (CA-2) |
| **Comisión de prueba** | Comisión de Arbitraje · LIGA | Aprueba P4 antes y después del plazo (CA-4) |
| **Programador de prueba** y **Presidente de prueba** | Programador y Presidente · LIGA | Solo en la semilla: crean y publican las jornadas |

Semilla por SQL como dueño del esquema: «Temporada prueba H-17» `ACTIVA` con parámetros v1 y un
**plazo de validación de 2 minutos** (valor de prueba, para ver vencer el plazo durante la corrida);
categoría «Libre (prueba H-17)», grupo A, equipos Halcones, Toros, Pumas y Lobos con dos jugadores
ficticios `ACTIVO` cada uno; la árbitra es del club Águilas, que no juega. Dos jornadas `PUBLICADO`
con cuatro partidos `EN_CURSO` el día de la prueba en la cancha «Unidad Deportiva · Cancha 1 (H-17)»:

| Partido | Juego | Marcador capturado | Criterio |
| --- | --- | --- | --- |
| P1 | Halcones vs. Toros, 08:00 | 2-1 | CA-1 |
| P2 | Pumas vs. Lobos, 10:00 | 0-0 | CA-2 |
| P3 | Halcones vs. Pumas, 12:00 | 1-3 | CA-3 y CA-5 |
| P4 | Toros vs. Lobos, 14:00 | 2-2 | CA-4 |

En la preparación ([respuestas](evidencias/H-17/respuestas-api.txt), «Preparación P1» a «P4») el
Capturista abre las cuatro cédulas, guarda la alineación (2 + 2), el marcador y las envía: las cuatro
quedan `PENDIENTE_VALIDACION` con `plazoVenceEn` dos minutos después del envío.

## 3. Escenarios

### CA-1 · La aprobación del central finaliza el partido y publica el resultado (RF-048, RF-125, RF-056)

> Dada una cédula PENDIENTE_VALIDACION, cuando el árbitro central designado la aprueba, entonces el
> partido pasa a FINALIZADO y existe un resultado oficial vigente visible en el portal.

**Resultado obtenido** sobre P1 ([respuestas](evidencias/H-17/respuestas-api.txt), CA-1a a CA-1c):

| Petición | Respuesta |
| --- | --- |
| Árbitra: `POST /cedulas/{id}/aprobacion` | `200` con `estado: APROBADA`, `aprobadaPor: Árbitra de prueba`, `aprobadaPorComision: false` y `partido.estado: FINALIZADO` |
| `GET /partidos/{id}` | `estado: FINALIZADO` con `resultado` 2-1 |
| `GET /api/v1/publico/resultados` **sin token** | `200` con Halcones 2 – Toros 1 |

En la base ([consultas](evidencias/H-17/base-y-auditoria.txt)) P1 tiene un único resultado, versión 1,
`origen: CEDULA`, `vigente: true`, ligado a la cédula aprobada; el historial del partido registra
`EN_CURSO → FINALIZADO` con el motivo «Cédula aprobada por el árbitro central» (RF-045), y la
auditoría `APROBAR_CEDULA` con `porComision: false` y el `resultadoId`. El portal `/resultados`
muestra solo los dos partidos con cédula aprobada (P1 y, después, P4); P2 y P3 no aparecen
([captura](evidencias/H-17/05-portal-resultados.png)).

**Resultado:** ✅ Aprobado.

### CA-2 · La devolución exige observaciones y la cédula devuelta se reabre (RF-123, DEC-225)

> Dada una devolución, cuando no lleva observaciones, entonces se rechaza; con observaciones, la
> cédula pasa a DEVUELTA y el capturista puede reabrirla.

**Resultado obtenido** sobre P2 ([respuestas](evidencias/H-17/respuestas-api.txt), CA-2a a CA-2c):

| Petición | Respuesta |
| --- | --- |
| Árbitra: `POST /cedulas/{id}/devolucion` con `{}` | `400 RF-123` «Explica qué debe corregirse con 10 a 1000 caracteres: el Capturista las verá al reabrir la cédula.» |
| Árbitra: la misma con «Falta el gol del visitante en el minuto 80» | `200` con `estado: DEVUELTA` y `devueltaObservaciones` con ese texto |
| Capturista: `POST /cedulas/{id}/reapertura` | `200` con `estado: EN_CAPTURA` |

El historial de la cédula guarda `PENDIENTE_VALIDACION → DEVUELTA` con las observaciones como motivo y
`DEVUELTA → EN_CAPTURA` por el Capturista. La auditoría registra `DEVOLVER_CEDULA` y `REABRIR_CEDULA`
sin el texto libre (DEC-231). P2 sigue `EN_CURSO` y sin resultado.

**Resultado:** ✅ Aprobado.

### CA-3 · Quien capturó la cédula no la aprueba (VAL-021)

> Dado quien capturó la cédula, cuando intenta aprobarla, entonces se rechaza con VAL-021.

**Resultado obtenido** sobre P3 ([respuestas](evidencias/H-17/respuestas-api.txt), CA-3 y CA-4c):

| Petición | Respuesta |
| --- | --- |
| Capturista: `POST /cedulas/{id}/aprobacion`, plazo vigente | `403 VAL-021` «Quien capturó la cédula no puede aprobarla.» |
| La misma con el plazo ya vencido | `403 VAL-021`, mismo mensaje |

F-28 lo recuerda bajo el título («Quien capturó una cédula no puede aprobarla»,
[captura](evidencias/H-17/01-f28-en-plazo.png)). P3 sigue `PENDIENTE_VALIDACION`.

**Resultado:** ✅ Aprobado.

### CA-4 · La Comisión aprueba solo con el plazo vencido y queda registrada (RF-124, DEC-224)

> Dado el plazo vencido, cuando la Comisión aprueba, entonces se registra como aprobada por comisión;
> antes del plazo se rechaza (RF-124).

**Resultado obtenido** sobre P4 ([respuestas](evidencias/H-17/respuestas-api.txt), CA-4a y CA-4b):

| Momento | Acción | Respuesta |
| --- | --- | --- |
| Antes de las 17:57:44 | Comisión: `POST /cedulas/{id}/aprobacion` | `409 RF-124` «La Comisión puede aprobar a partir del 30/11/2026 a las 17:57» |
| Antes del plazo | F-28, pestaña «En plazo» | P3 y P4 con «Quedan 1 min» y solo «Ver cédula» ([captura](evidencias/H-17/01-f28-en-plazo.png)) |
| Vencido el plazo | F-28, pestaña «Plazo vencido» | P3 y P4 con «Venció hace menos de 1 min» y el botón «Aprobar» ([captura](evidencias/H-17/02-f28-plazo-vencido.png)) |
| Vencido el plazo | «Aprobar» en P4 | El modal muestra Toros 2 – 2 Lobos y avisa «Se registrará como aprobada por la Comisión de Arbitraje porque venció el plazo del árbitro» ([captura](evidencias/H-17/03-f28-confirmar-comision.png)) |
| Vencido el plazo | «Aprobar y oficializar» | «Cédula aprobada. El resultado ya es oficial.»; P4 sale de la bandeja ([captura](evidencias/H-17/04-f28-aprobada-comision.png)) |
| Después | `GET /partidos/{id}/cedula` | `estado: APROBADA`, `plazoVencido: true`, `aprobadaPorComision: true`, `aprobadaPor: Comisión de prueba`, `partido.estado: FINALIZADO` |

En la base P4 tiene su resultado 2-2 versión 1 registrado por la Comisión; el historial dice «Cédula
aprobada por la Comisión de Arbitraje (plazo vencido)» y la auditoría `APROBAR_CEDULA` lleva
`porComision: true`. La tarea programada de H-17.2 marcó el vencimiento de P3 (`MARCAR_PLAZO_VENCIDO`
por «Sistema»).

**Resultado:** ✅ Aprobado.

### CA-5 · Ninguna otra vía crea un resultado oficial (RF-048, VAL-009)

> Ninguna otra vía crea un resultado oficial.

**Resultado obtenido** ([respuestas](evidencias/H-17/respuestas-api.txt), CA-5a a CA-5c):

| Intento | Respuesta |
| --- | --- |
| Comisión: `POST /partidos/{P3}/resultados` con 3-0 | `404`: la API no tiene ninguna ruta para registrar un resultado |
| `INSERT INTO siglim.resultados` de P3 con `origen: CEDULA`, como `siglim_app` (el rol del backend) y con la cédula aún en validación | `ERROR RF-048` «El resultado oficial por cédula requiere una cédula aprobada del partido.» (trigger `tg_resultados_version`) |
| `UPDATE siglim.cedulas SET goles_local = 5` de P1 ya aprobada, como `siglim_app` | `ERROR RF-048` «Una cédula aprobada no se modifica; el resultado solo cambia por resolución.» (trigger `tg_cedulas_validar`) |

En el código, el único `INSERT INTO resultados` del backend está en `CedulaRepository`, dentro de la
aprobación. Al cierre de la corrida solo existen los dos resultados de cédulas aprobadas (P1 y P4).

**Resultado:** ✅ Aprobado.

## 4. Resumen

| Escenario | Resultado |
| --- | --- |
| CA-1 La aprobación del central finaliza y publica | ✅ Aprobado |
| CA-2 Devolución con observaciones y reapertura | ✅ Aprobado |
| CA-3 Quien capturó no aprueba (VAL-021) | ✅ Aprobado |
| CA-4 La Comisión solo con el plazo vencido (RF-124) | ✅ Aprobado |
| CA-5 Ninguna otra vía crea un resultado oficial | ✅ Aprobado |

## 5. Pruebas automáticas relacionadas

| Suite | Comando | Resultado |
| --- | --- | --- |
| Backend unitarias | `./mvnw verify -Dtest=CedulaServiceTest,CedulaControllerTest,PlazoCedulasServiceTest` | `CedulaServiceTest` 56, `CedulaControllerTest` 98 y `PlazoCedulasServiceTest` 6: 160 pruebas, 0 fallos |
| Backend integración (Testcontainers) | `-Dit.test=CedulasIT,PlazoCedulasIT` | `CedulasIT` 24 y `PlazoCedulasIT` 8: 32 pruebas, 0 fallos |
| Frontend | `npx vitest run src/features/partidos/cedula` | 5 archivos, 48 pruebas, 0 fallos |

| Criterio | Pruebas que ya lo cubren |
| --- | --- |
| CA-1 | `CedulasIT` «H-17 criterio 1 · RF-048 · RF-125: el central aprueba; partido FINALIZADO y resultado vigente publicado»; `CedulaServiceTest` «RF-048 · RF-125 · DEC-226: el central aprueba: cédula, partido, resultado, auditoría y evento en ese orden»; `PantallaValidacionCedula.test` «H-17.3 · criterio 1 · RF-048: …» |
| CA-2 | `CedulaServiceTest` «RF-123 · DEC-225: sin observaciones, cortas o largas responde 400 RF-123…» y «RF-123 · DEC-225: el central devuelve con observaciones recortadas; la auditoría no lleva el texto»; `CedulaControllerTest` «RF-123 · DEC-225: POST /cedulas/{id}/devolucion pasa las observaciones…»; `PantallaValidacionCedula.test` «H-17.3 · criterio 2 · DEC-238: …» y «… DEC-239: un 400 RF-123 …» |
| CA-3 | `CedulasIT` «H-17 criterio 3 · VAL-021: quien capturó la cédula no puede aprobarla; el trigger lo repite»; `CedulaServiceTest` «VAL-021: quien capturó la cédula recibe 403 aunque tenga APROBAR y sea el central»; `PantallaValidacionCedula.test` «H-17.3 · criterio 3 · DEC-235: …» |
| CA-4 | `CedulasIT` «H-17 criterio 4 · RF-124 · DEC-224: la Comisión aprueba solo con el plazo vencido y lo marca»; `CedulaServiceTest` «RF-124 · DEC-224: la Comisión no aprueba antes de que venza el plazo…» y «… con el plazo efectivamente vencido…»; `PlazoCedulasIT`; `PantallaBandejaCedulas.test` «H-17.3 · criterio 4 · RF-124: «Aprobar» de una fila vencida abre el modal de la Comisión y aprueba» |
| CA-5 | `CedulasIT` «H-17 criterio 5 · RF-123: un árbitro asistente no aprueba y uno no designado ni la encuentra»; el rechazo del trigger a un resultado sin cédula aprobada solo se comprueba en esta corrida |

## 6. Defectos y observaciones

**D-1 · La árbitra ve la cédula sin alineaciones.** En F-27 la árbitra central designada ve P3 con
«Sin jugadores alineados» en los dos equipos ([captura](evidencias/H-17/06-f27-arbitra-plazo-vencido.png)),
aunque la base tiene 4 alineados. `GET /partidos/{P3}/cedula` devuelve `alineaciones: []` a la árbitra
y 4 al Capturista y a la Comisión. Causa probable: `CedulaRepository.alineaciones` une
`registros_jugador` y `personas`, cuyas políticas RLS (`registros_leer`, `personas_leer`) solo dejan
ver al ámbito `PROPIO` sus propios registros, así que el `JOIN` descarta a los jugadores. No
contradice los cinco criterios, pero el árbitro valida sin ver la alineación que aprueba. Los eventos
del partido podrían tener el mismo efecto; en esta corrida no se capturaron eventos. Se propone
registrarlo como defecto de M-08 para corregirlo fuera de H-17.4.

**O-1 · El plazo de la prueba no es el real.** Se usaron 2 minutos en `plazo_validacion_cedula` para
ver vencer el plazo durante la corrida; el valor sigue siendo configuración `[DEMO]` (DEC-72).

## 7. Conclusión

H-17 cumple sus cinco criterios: la aprobación del árbitro central finaliza el partido y publica el
resultado oficial en el portal en una sola operación; la devolución exige observaciones y la cédula
devuelta se reabre; quien capturó nunca aprueba; la Comisión solo aprueba con el plazo vencido y queda
registrada como aprobada por comisión; y ni la API ni la base aceptan otra vía para crear o modificar
un resultado oficial. **H-17 puede cerrarse.** El defecto D-1 no bloquea los criterios, pero conviene
corregirlo antes de la demostración de F-27.
