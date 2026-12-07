# Prueba de aceptación · H-27 Abrir expedientes desde la cédula y resolverlos con sanción

| Campo | Valor |
| --- | --- |
| Historia | H-27 (SCRUM-205) · subtarea H-27.4 (SCRUM-350) |
| Requisitos | RF-057, RF-058, RF-062, RF-063, RF-064, RF-065, VAL-012, VAL-013, RN-046, RN-057, RF-093 |
| Pantallas | F-30 (expedientes), F-31 (resolución), F-32 (catálogos, solo preparación), cédula (H-16) |
| Versión probada | `develop` en `7401f5c`, con las migraciones hasta `20261201090000` |
| Fecha | 2026-12-01 |
| Ejecutó | López Meza Leonardo (Scrum Master y responsable de calidad), con capturas de Claude |
| Resultado global | **Aprobado** (5 de 5 criterios y 1 de 1 verificación complementaria, sin defectos) |

**Terminado cuando (SCRUM-350):** escenario incidencia → sanción → bloqueo.

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | Proyecto compartido de Supabase (PostgreSQL 17), migraciones de `develop` aplicadas por la integración de GitHub (DEC-52) |
| Autenticación | Supabase Auth del mismo proyecto, inicio de sesión con correo |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080` |
| Frontend | `npm run dev` en Vite, proxy hacia el backend |
| Navegador | Google Chrome en Windows con dos sesiones a la vez: **A** en `http://localhost:5173` y **B** en `http://[::1]:5173` (cada origen guarda su sesión) |

Estado inicial del compartido, comprobado en la base antes de la corrida:

- 0 incidencias, 0 expedientes, 0 resoluciones, 0 sanciones y 0 resultados oficiales.
- Una sola cédula: la del partido **P1**, `PENDIENTE_VALIDACION` con el plazo vencido, marcador 3-0 y
  alineado solo **Miguel Ángel Torres** (CamiloSextos Lobos, único jugador con registro activo).
- Tipos de incidencia activos que abren expediente: `EXPULSION` y `RINA` (RN-046).
- Ningún artículo activo sanciona a un jugador: solo `DEMO-1` a `DEMO-3` (baja de equipo) y los
  `ACEP-H26-*`, desactivados.
- Ninguna cuenta tiene el rol Comisión Disciplinaria, el único con `disciplina.expediente:RESOLVER`.

## 2. Cuentas y datos de prueba

Las cuentas se identifican por su rol; sus correos y contraseñas no se publican en el repositorio.

| Cuenta | Rol y ámbito | Permisos relevantes | Sesión |
| --- | --- | --- | --- |
| **Administrador** | Administrador general · Liga | `disciplina.catalogo:EDITAR`, auditoría, usuarios | A |
| **Comisión Disciplinaria** | Comisión Disciplinaria · Liga (cuenta nueva, se crea en la preparación) | `disciplina.expediente:CONSULTAR` y `:RESOLVER` | A |
| **Árbitro** | Árbitro · Propio (central de P1) | `partidos.cedula:APROBAR` | B |
| **Capturista** | Capturista · Liga | `partidos.cedula:CAPTURAR` | B |

| Dato | Valor |
| --- | --- |
| Partido **P1** | CamiloSextos Lobos vs CamiloSextos Toros, 28 nov 2026 19:30, Libre Demostración, jornada 1, `EN_CURSO`, árbitro central: Árbitro de prueba |
| Partido **P2** | CamiloSextos Lobos vs CamiloSextos Toros, 25 nov 2026 10:29, Libre Demostración, jornada 11, `EN_CURSO`, sin cédula |
| Jugador **J1** | Miguel Ángel Torres, CamiloSextos Lobos |
| Artículo **A1** | Número `ACEP-H27-1`, «Suspensión de 1 partido por expulsión (aceptación H-27)», suspensión por **1 partido**, sujeto **Jugador**, efecto **Hacia adelante**, **sin** aplicación automática |

A1 se queda activo para las pruebas B-18.3, B-19.3 y B-22.3 y se **desactiva** al cierre de las pruebas
del Sprint 4 (4 dic 2026). Desactivarlo no cambia la resolución ya emitida (RN-005).

## 3. Preparación de datos

Se hace con la interfaz, sin SQL directo, siguiendo las reglas de la cédula: el contenido solo se
modifica `EN_CAPTURA` (RF-122), solo el central vigente devuelve (RF-123), quien capturó nunca aprueba
(VAL-021) y la cédula solo se abre con el partido `EN_CURSO` (RF-025).

| Paso | Sesión y cuenta | Acción | Resultado esperado |
| --- | --- | --- | --- |
| P-1 | A · Administrador | **Usuarios** (H-03): crear la cuenta de la Comisión Disciplinaria con el rol Comisión Disciplinaria, ámbito Liga | La cuenta queda activa con el rol |
| P-2 | A · Administrador | **Disciplina → Catálogos disciplinarios** (`/app/disciplina/catalogos`), pestaña Artículos: crear A1 | A1 aparece activo, sin marca de demostración |
| P-3 | B · Árbitro | Abrir la cédula de P1 y **Devolver** con la observación «Falta registrar la expulsión de Torres (aceptación H-27)» | Cédula `DEVUELTA`; la marca de plazo vencido se limpia (DEC-228) |
| P-4 | B · Capturista | **Reabrir** la cédula de P1 y registrar la incidencia **Expulsión**, minuto 80, descripción «Expulsión por juego brusco grave (aceptación H-27)», involucrado J1; **Enviar** | Cédula `PENDIENTE_VALIDACION` con un plazo nuevo |

**Resultado de la preparación:** los cuatro pasos se cumplieron como se esperaba. Tras P-4 la cédula
quedó pendiente con plazo hasta el 3 dic 2026, 17:37. P1 tenía el marcador 3-0 por no presentación de
CamiloSextos Toros (DEC-24), así que J1 era el único alineado (suplente, playera 10).

## 4. Escenarios

### CA-1 · La cédula aprobada con una incidencia que abre expediente crea un expediente ABIERTO con sus involucrados (RF-057, RF-058, RN-046) — **Aprobado**

> Dada una cédula aprobada con incidencia que abre expediente, entonces se crea un expediente ABIERTO
> con sus involucrados.

**Pasos**

1. Sesión B · **Árbitro**: abrir la cédula de P1 y pulsar **Aprobar**.
2. Sesión A · **Comisión Disciplinaria**: abrir **Disciplina → Expedientes** (`/app/disciplina/expedientes`).
3. Abrir el detalle del expediente nuevo.

**Resultado esperado**

- La cédula queda `APROBADA` y P1 pasa a `FINALIZADO` con resultado oficial 3-0 (H-17).
- En la bandeja aparece un expediente con folio `EXP-2026-0001`, estado **Abierto** y origen Incidencia.
- El detalle muestra la incidencia (Expulsión, minuto 80, descripción) y a J1 como involucrado, con
  CamiloSextos Lobos.
- Solo se abre un expediente (la incidencia tiene un solo tipo que lo pide).

**Resultado obtenido**

- La cédula quedó **Aprobada** («Aprobada por Árbitro de prueba el 1 dic 2026, 17:40. El resultado es
  oficial»). En la base, P1 está `FINALIZADO` con resultado vigente 3-0, versión 1, origen `CEDULA`.
- La bandeja de la Comisión muestra **un** expediente, `EXP-2026-0001`, **Abierto**, origen Cédula,
  «Expulsión · Minuto 80» e involucrado Miguel Ángel Torres Vega.
- El detalle muestra la incidencia completa, el partido y a J1 como involucrado (Jugador), con la
  acción **Iniciar revisión**.

**Evidencias:** `CA1-cedula-aprobada.png`, `CA1-bandeja-expediente-abierto.png`, `CA1-detalle-involucrados.png`.

### CA-5 · Sin artículo identificado, el expediente queda en revisión (VAL-012) — **Aprobado**

> Sin artículo identificado, el expediente queda en revisión.

Se ejecuta antes que CA-2 porque necesita el expediente sin resolver.

**Pasos**

1. Sesión A · **Comisión Disciplinaria**: en el detalle, pulsar **Iniciar revisión**.
2. Abrir **Resolver** (F-31), escribir los fundamentos y dejar el artículo sin elegir; intentar emitir.
3. Volver al detalle.

**Resultado esperado**

- El expediente pasa a **En revisión**.
- La resolución no se emite: el formulario o la API responden `422 VAL-012` con un mensaje que pide el artículo.
- El expediente sigue **En revisión** y sin resolución.

**Resultado obtenido**

- Al iniciar la revisión el expediente pasó a **En revisión** («Revisión iniciada. Ya puedes resolver
  el expediente»).
- Con los fundamentos escritos y sin artículo, **Revisar y emitir** no abrió la confirmación. El
  formulario marcó «Elige el artículo del reglamento. Sin artículo, el expediente sigue en revisión».
- En la base el expediente siguió `EN_REVISION` con 0 resoluciones.
- La validación se hizo en el formulario, así que la petición no llegó a la API. El `422 VAL-012` del
  servicio lo cubren `ExpedientesServiceTest` y `ExpedientesIT`.

**Evidencias:** `CA5-en-revision.png`, `CA5-sin-articulo-val012.png`.

### CA-2 · La resolución con artículo y fundamentos pasa el expediente a RESUELTO y la sanción calcula su vigencia (RF-062, RF-063, VAL-013) — **Aprobado**

> Dada una resolución con artículo y fundamentos, cuando se emite, entonces el expediente pasa a
> RESUELTO y la sanción calcula su vigencia.

**Pasos**

1. Sesión A · **Comisión Disciplinaria**: en F-31 elegir A1, escribir los fundamentos «Expulsión por
   juego brusco grave registrada en la cédula del 28 nov (aceptación H-27)» y agregar la sanción a J1.
2. Revisar la vista previa de efectos y **Emitir** la resolución.
3. Ver el detalle del expediente y la lista de sanciones.

**Resultado esperado**

- La sanción toma del artículo el tipo **Suspensión por partidos**, sujeto **Jugador**, **1 partido** y
  efecto **Hacia adelante** (VAL-013); no ofrece fecha de fin (RF-063).
- El expediente pasa a **Resuelto** con la resolución (A1, fundamentos, fecha y quién resolvió).
- La sanción a J1 queda **Vigente** desde la fecha de la resolución (1 dic 2026, zona de México).

**Resultado obtenido**

- Al elegir A1, el formulario agregó la sanción 1 con J1 como jugador sancionado, **1 partido**
  («Prellenado con el valor del artículo») y **vigente desde 12/01/2026**, sin campo de fecha de fin.
  Los artículos `DEMO-*` (baja de equipo) aparecen deshabilitados con «No hay equipos involucrados en
  la incidencia».
- La vista previa y la confirmación dicen «Suspensión por 1 partido. Desde el 1 dic 2026 hasta cumplir
  1 partido» y «No podrá alinearse en ninguna cédula mientras la sanción esté vigente».
- Tras emitir: «Resolución emitida. El expediente quedó resuelto». El detalle muestra **Resuelto**, el
  artículo, los fundamentos, la fecha (1 dic 2026, 17:42) y la sanción **Vigente** («0 de 1 partido»).
- En la base: sanción `SUSPENSION_PARTIDOS`, `JUGADOR`, `HACIA_ADELANTE`, `partidos = 1`,
  `partidos_cumplidos = 0`, `vigente_desde = 2026-12-01`, `vigente_hasta = NULL`, `VIGENTE`.

**Evidencias:** `CA2-formulario-resolucion.png`, `CA2-vista-previa.png`, `CA2-expediente-resuelto-sancion-vigente.png`.

### CA-4 · Las resoluciones no se modifican (RF-065) — **Aprobado**

> Las resoluciones no se modifican.

**Pasos**

1. Sesión A · **Comisión Disciplinaria**: en el detalle del expediente resuelto, revisar las acciones disponibles.
2. Abrir por URL `/app/disciplina/expedientes/<id>/resolucion` e intentar emitir otra resolución.

**Resultado esperado**

- El expediente resuelto no ofrece editar, borrar ni volver a resolver.
- El intento por URL no guarda nada: `409 RF-062` («el expediente está resuelto») o la pantalla lo
  impide. La resolución original no cambia. (`tg_resoluciones_inmutable` lo cubre en la base y lo
  prueban `ExpedientesIT`.)

**Resultado obtenido**

- El expediente resuelto no tiene botones de acción; la sección Resolución dice «Las resoluciones no
  se modifican» (se ve en `CA2-expediente-resuelto-sancion-vigente.png`).
- Por URL, la pantalla de resolución dice «Este expediente ya no se puede resolver. Ya tiene una
  resolución, y las resoluciones no se modifican» y solo ofrece **Ir al expediente**; no hay
  formulario que enviar, así que la petición no llega al `409 RF-062`, que cubren las pruebas del
  backend.

**Evidencias:** `CA2-expediente-resuelto-sancion-vigente.png`, `CA4-segunda-resolucion-bloqueada.png`.

### CA-3 · Un jugador suspendido no se puede alinear (RF-064, RN-057, RF-020) — **Aprobado**

> Dado un jugador suspendido, cuando se alinea, entonces se rechaza.

**Pasos**

1. Sesión B · **Capturista**: abrir el partido P2 y **Abrir cédula**.
2. En la alineación de CamiloSextos Lobos, revisar la lista de jugadores disponibles.
3. Intentar alinear a J1 y guardar.

**Resultado esperado**

- J1 aparece **no elegible** con la causa `RF-020` («tiene una sanción vigente que le impide jugar»).
- Si la pantalla deja intentarlo, el guardado responde `422 VAL-002` con un error `RF-020` para J1 y
  no se guarda la alineación (`tg_alineaciones_validar`).

**Resultado obtenido**

- La cédula de P2 se abrió `EN_CAPTURA` con el Capturista.
- En CamiloSextos Lobos, J1 aparece tachado, con la casilla deshabilitada y el mensaje «“Miguel Ángel
  Torres Vega” tiene una sanción vigente que le impide jugar» (causa `RF-020` de
  `GET …/jugadores-disponibles`). La pantalla no deja alinearlo.
- En la base, la cédula de P2 sigue con 0 alineados. El rechazo del servidor (`422 VAL-002` con
  `RF-020`) no se pudo provocar desde la pantalla; lo garantizan `tg_alineaciones_validar` y las
  pruebas de la cédula (H-16).

**Evidencia:** `CA3-jugador-no-elegible.png`.

### V-1 · Auditoría de la apertura y la resolución (RF-093), complementaria — **Aprobado**

1. Sesión A · **Administrador**: **Administración → Auditoría**, filtro Módulo **M-09 · Disciplina**.

**Resultado esperado:** eventos `ABRIR_EXPEDIENTE` (folio, origen `INCIDENCIA`, tipo `EXPULSION`, un
involucrado), `INICIAR_REVISION_EXPEDIENTE` y `RESOLVER_EXPEDIENTE`, sin fundamentos, descripciones ni
datos personales.

**Resultado obtenido**

- `ABRIR_EXPEDIENTE` (17:40:33) a nombre del **Árbitro de prueba**, quien aprobó la cédula, con folio,
  origen `INCIDENCIA`, cédula, partido, incidencia, `tipoIncidencia: EXPULSION` e `involucrados: 1`.
- `INICIAR_REVISION_EXPEDIENTE` (17:40:58) y `RESOLVER_EXPEDIENTE` (17:42:15) a nombre de la
  **Comision Disciplinaria**. El segundo lleva el número de artículo, los identificadores y los datos
  de la sanción.
- Ningún detalle guarda fundamentos, descripciones ni nombres. También aparece `REGISTRAR_ARTICULO`
  (17:22:45) de la preparación P-2.

**Evidencias:** `V1-auditoria.png`, `V1-auditoria-detalle-apertura.png`.

## 5. Resultados

| Escenario | Resultado |
| --- | --- |
| CA-1 | Aprobado |
| CA-2 | Aprobado |
| CA-3 | Aprobado |
| CA-4 | Aprobado |
| CA-5 | Aprobado |
| V-1 | Aprobado |

## 6. Defectos encontrados

Ninguno.

## 7. Observaciones (no bloquean)

- **O-1.** La suspensión por partidos no tiene fecha de fin y hoy nada incrementa
  `sanciones.partidos_cumplidos`, así que la sanción de J1 sigue vigente hasta que se implemente su
  cumplimiento. Es esperado: `ExpedientesService` deja los efectos para B-22 y H-28.
- **O-2.** Queda en el compartido la cédula de P2 `EN_CAPTURA` sin alineación, y P1 `FINALIZADO` con
  resultado oficial. Los dos sirven para pruebas posteriores (B-18.3 reutiliza el expediente).
- **O-3.** En la validación de la cédula (F-27), el **Árbitro** (ámbito Propio) ve «Sin jugadores
  alineados» en CamiloSextos Lobos y la incidencia con «Involucrados:» vacío. El Capturista sí ve a J1
  alineado e involucrado. La respuesta de la cédula no trae las alineaciones ni los involucrados para el
  árbitro, probablemente porque RLS no le deja leer los registros y las personas de los equipos. No
  impide aprobar, pero el árbitro valida sin ver a quién se alineó ni a quién se expulsó. Conviene
  revisarlo con H-17 (cédula y RLS del árbitro). Evidencia: `O3-arbitro-sin-alineados-ni-involucrados.png`.
- **O-4.** El artículo A1 (`ACEP-H27-1`) queda **activo** para B-18.3, B-19.3 y B-22.3; se desactiva
  al cierre de las pruebas del Sprint 4 (4 dic 2026).

## 8. Conclusión

H-27 cumple el «Terminado cuando» de SCRUM-350, el escenario incidencia → sanción → bloqueo:
- La expulsión registrada en la cédula abrió el expediente automáticamente al aprobarse.
- La Comisión Disciplinaria lo resolvió con un artículo del catálogo, y la sanción nació vigente con
  su vigencia calculada.
- El jugador sancionado ya no se puede alinear en otro partido.
- Sin artículo, el expediente se queda en revisión, y la resolución emitida no se puede volver a hacer.

No hubo defectos. Quedan cuatro observaciones; la que más conviene atender es O-3 (lo que ve el árbitro
al validar).
