# Prueba de aceptación · B-10 Consultar el historial de designaciones

| Campo | Valor |
| --- | --- |
| Historia | B-10 (SCRUM-219) · subtarea B-10.3 (clave de Jira por confirmar) · Sprint 4 · Could · Low · 1 SP |
| Requisitos | RF-024, RN-005, VAL-015, VAL-024, UI-025, DEC-78, DEC-260 a DEC-266 |
| Pantallas | F-24 (`/app/programacion/designaciones`): pestaña «Historial por árbitro» y diálogo «Historial» de cada partido |
| Implementó | Leonardo (B-10.1 #230, B-10.2 #233) |
| Versión probada | `develop` en `cef58ce` (incluye `6e8af66` y `2b10a12`) |
| Fecha | 2026-12-01 |
| Ejecutó | Geovani (prueba cruzada, DEC-50), con un agente de IA en el entorno local |
| Resultado global | **Aprobado** (5 de 5 criterios); sin defectos de B-10, dos observaciones |

Terminado cuando (B-10.3): evidencia de la consulta **por árbitro** y **por partido**, y del **`404`
fuera de ámbito**. B-10 es una historia B y el backlog no trae criterios numerados, así que esta
prueba los numera de CA-1 a CA-5 a partir de RF-024, de DEC-260 a DEC-262 y del contrato de las
convenciones de API §6.5 («Historial de designaciones»).

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | PostgreSQL 17 local y efímero (Docker `postgres:17-alpine`), con la simulación de Supabase ([`mock_supabase.sql`](../../../supabase/pruebas/mock_supabase.sql)) y las 20 migraciones del repositorio aplicadas (B-10 no agrega migración, DEC-262) |
| Autenticación | Servidor local que simula Supabase Auth: publica el JWKS con una llave ES256 y responde el inicio de sesión con contraseña de las cuentas ficticias |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8091`, Java 25 y Spring Boot 4.1, con `DB_URL` y `SUPABASE_URL` hacia la base y la autenticación locales |
| Frontend | Vite en `http://localhost:5183` con `VITE_API_URL` hacia el backend local |
| Navegador | Panel de navegador del entorno de pruebas, ventana emulada de 1280 × 860 px |

La prueba corrió sobre una **base local efímera**: **no se tocó el proyecto compartido de
Supabase**. Las designaciones se hicieron por la API como la Comisión de Arbitraje (no se
sembraron por SQL), así que pasaron por las reglas de B-14 y quedaron auditadas. El arnés de
autenticación, la semilla y los guiones viven fuera del repositorio; aquí solo se versionan este
documento y sus evidencias. Al terminar se borró el contenedor.

## 2. Cuentas y datos de prueba

Las cuentas se identifican por su rol; sus correos y contraseñas no se publican. En la matriz
inicial tienen `arbitraje.designacion:CONSULTAR` la Comisión de Arbitraje, el Programador y el
Árbitro; la Directiva de club no lo tiene.

| Cuenta | Rol y ámbito | Uso en la prueba |
| --- | --- | --- |
| **Comisión de Arbitraje** | `COMISION_ARBITRAJE` · LIGA | Designa, sustituye y retira; consulta todo |
| **Árbitro Arturo** | `ARBITRO` · PROPIO (perfil vinculado a la persona de Arturo) | Solo ve lo suyo en jornadas publicadas |
| **Comisión ámbito Club Venados** | `COMISION_ARBITRAJE` · CLUB Venados (asignación configurada para la prueba, ADR-0007) | Ámbito `CLUB` de DEC-261 |
| **Directiva Águilas** | `DIRECTIVA_CLUB` · CLUB Águilas | Sin el permiso: `403` |

Datos ficticios (Temporada local B-10, Libre B-10 · grupo A, Cancha Unidad Deportiva B-10). Los
árbitros son de clubes que no juegan esos partidos, porque VAL-019 impide designar a un árbitro del
club de uno de los equipos.

| Partido | Jornada | Designaciones (en el orden en que se hicieron) |
| --- | --- | --- |
| **P1** Halcones vs Toros, sáb 5 dic 10:00 | 1 · `PUBLICADO` | Bruno central → Carlos asistente → **sustitución**: Arturo central, motivo «El árbitro central se lesionó en el calentamiento» → **retiro** de Carlos, motivo «El asistente avisó que no puede asistir» |
| **P2** Pumas vs Lobos, sáb 5 dic 12:30 | 1 · `PUBLICADO` | Carlos central, Bruno asistente |
| **P3** Halcones vs Pumas, sáb 12 dic 10:00 | 2 · `BORRADOR` | Arturo central |

Árbitros: **Arturo Central** y **Bruno Asistente** (Club Águilas), **Carlos Toros** (Club Venados).
Las personas son ficticias y sus CURP tienen formato válido pero no corresponden a nadie.

## 3. Escenarios

### CA-1 · Consulta por árbitro (RF-024, DEC-262)

> La Comisión elige un árbitro en «Historial por árbitro» y ve todas sus designaciones, vigentes y
> sin vigencia, de la más reciente a la más antigua, con función, partido, jornada, fecha de
> designación y, si ya no está vigente, el motivo. Los filtros `vigente`, `desde`/`hasta` y la
> paginación responden con el total de la misma condición.

**Resultado obtenido** ([respuestas](evidencias/B-10/respuestas-api.txt), §2):

| Consulta `GET /arbitros/{id}/designaciones` | Respuesta |
| --- | --- |
| Bruno | `200`, `Cache-Control: no-store`, **2**: asistente vigente en P2; central **sin vigencia** en P1 con «El árbitro central se lesionó en el calentamiento» |
| Arturo | `200`, **2**: central en P3 (jornada 2, `BORRADOR`) y central en P1, ambas vigentes |
| Bruno con `vigente=false` | `200`, **1**: la de P1 sin vigencia |
| Arturo con `desde=2026-12-01`, `hasta=2026-12-08` | `200`, **1**: solo P1 (P3 empieza el 12 dic) |
| Bruno con `tamano=1` | `200`, 1 elemento, `totalElementos: 2`, `totalPaginas: 2` |

En F-24, la pestaña «Historial por árbitro» con Bruno muestra «2 designaciones, de la más reciente a
la más antigua», la de P2 con «Vigente» y la de P1 con «Sin vigencia» y su motivo
([captura](evidencias/B-10/CA1-historial-arbitro-bruno.png)). Con Arturo, la de P3 lleva la
insignia «Jornada sin publicar» ([captura](evidencias/B-10/CA1-historial-arbitro-arturo-borrador.png)).
El árbitro elegido queda en la URL (`?vista=historial&arbitroId=…`).

**Resultado:** ✅ Aprobado.

### CA-2 · Consulta por partido: sustitución y retiro se conservan (RF-024, RN-005)

> El historial de un partido muestra a los árbitros actuales y a los que dejaron de estar, sin
> perder ninguna fila; la sustitución se entiende por la designación siguiente y su motivo.

**Resultado obtenido** ([respuestas](evidencias/B-10/respuestas-api.txt), §3):

- `GET /partidos/{P1}/designaciones` responde `200`, `no-store`, **3** filas en este orden: Arturo
  central **vigente**; Carlos asistente **sin vigencia** («El asistente avisó que no puede asistir»);
  Bruno central **sin vigencia** («El árbitro central se lesionó en el calentamiento»). Cada fila trae
  el árbitro con su club y el partido con cancha, equipos, categoría, grupo y jornada.
- Con `vigente=true`, solo la de Arturo (`totalElementos: 1`).
- En F-24, el botón «Historial» de la tarjeta de P1 abre el diálogo «Historial de designaciones ·
  Halcones Primera vs Toros Primera · Sáb 5 dic 2026, 10:00» con las mismas tres filas y el filtro
  «Todas / Vigentes / Sin vigencia» ([captura](evidencias/B-10/CA2-historial-partido-dialogo.png)).
- En la base, `siglim.designaciones` conserva las seis filas: la sustituida y la retirada siguen ahí
  con `vigente = false` y su `motivo_cambio` ([base y auditoría](evidencias/B-10/base-y-auditoria.txt)).

**Resultado:** ✅ Aprobado.

### CA-3 · El árbitro solo ve lo suyo y solo en jornadas publicadas (DEC-261)

> Con ámbito `PROPIO`, el árbitro ve sus propias designaciones de jornadas `PUBLICADO`; del partido
> solo ve su fila, no la de los demás árbitros.

**Resultado obtenido** ([respuestas](evidencias/B-10/respuestas-api.txt), §4):

| Consulta del Árbitro Arturo | Respuesta |
| --- | --- |
| Su historial | `200`, **1**: P1. La de P3 no aparece porque la jornada 2 sigue en `BORRADOR` (la Comisión sí la ve en CA-1) |
| Partido P1 | `200`, **1**: solo su designación; no ve las filas de Bruno ni de Carlos |

**Resultado:** ✅ Aprobado.

### CA-4 · Fuera de ámbito responde `404`, igual que inexistente (VAL-024, DEC-261)

> Un árbitro o un partido que no existe o que queda fuera del ámbito responde `404 NO_ENCONTRADO`
> con el mismo mensaje, sin revelar si existe. Un partido del que no se ve ninguna designación
> también responde `404`.

**Resultado obtenido** ([respuestas](evidencias/B-10/respuestas-api.txt), §5). Todos los `404`
traen el mismo cuerpo: `codigo: NO_ENCONTRADO`, «El recurso no existe o no tienes acceso a él.».

| Cuenta | Consulta | Respuesta |
| --- | --- | --- |
| Árbitro Arturo | Historial de Bruno (otro árbitro) | `404` |
| Árbitro Arturo | Árbitro inexistente | `404`, el mismo cuerpo |
| Árbitro Arturo | P2 (no está designado) | `404` |
| Árbitro Arturo | P3 (está designado, pero la jornada está en `BORRADOR`) | `404` |
| Árbitro Arturo | Partido inexistente | `404`, el mismo cuerpo |
| Comisión ámbito Club Venados | Historial de Carlos (de su club) | `200`, 2 filas |
| Comisión ámbito Club Venados | Historial de Arturo (Club Águilas) | `404` |
| Comisión ámbito Club Venados | Árbitro inexistente | `404`, el mismo cuerpo |
| Comisión ámbito Club Venados | P1 | `200`, solo la fila de Carlos (sin vigencia) |
| Comisión ámbito Club Venados | P3 (sin árbitros de su club) | `404` |

**Resultado:** ✅ Aprobado.

### CA-5 · Permiso, validaciones y solo lectura (VAL-015, DEC-261, DEC-262)

> Sin `arbitraje.designacion:CONSULTAR`, `403 VAL-015`. Los parámetros inválidos responden
> `400 VALIDACION` antes que el `403` o el `404`. La respuesta no trae CURP ni quién designó, y
> consultar no se audita.

**Resultado obtenido** ([respuestas](evidencias/B-10/respuestas-api.txt), §6):

- Directiva Águilas, sobre Arturo (árbitro de su propio club) y sobre P1: `403 VAL-015`.
- Comisión con `tamano=0`, con `vigente=quiza` y con `hasta` anterior a `desde`: `400 VALIDACION`
  («La página empieza en 0 y el tamaño va de 1 a 100.», «La fecha «hasta» debe ser posterior a
  «desde».»).
- Árbitro Arturo con `tamano=0` sobre Bruno: `400`, no `404` (el orden de DEC-261).
- Sin token: `401 NO_AUTENTICADO`.
- Ninguna de las 33 respuestas contiene `curp` ni `designadoPor`.
- La auditoría tenía 7 eventos (las 6 designaciones y el retiro, con usuario y motivo) antes de las
  26 consultas y siguió con 7 después ([base y auditoría](evidencias/B-10/base-y-auditoria.txt)).

**Resultado:** ✅ Aprobado.

## 4. Resumen

| Escenario | Resultado |
| --- | --- |
| CA-1 Consulta por árbitro, filtros y paginación | ✅ Aprobado |
| CA-2 Consulta por partido; sustitución y retiro se conservan | ✅ Aprobado |
| CA-3 El árbitro solo ve lo suyo en jornadas publicadas | ✅ Aprobado |
| CA-4 Fuera de ámbito `404`, igual que inexistente | ✅ Aprobado |
| CA-5 Permiso, validaciones, sin datos personales y sin auditar la consulta | ✅ Aprobado |

## 5. Pruebas automáticas relacionadas

Verificación ejecutada sobre `cef58ce` el 1-dic-2026 (detalle en
[`pruebas-automaticas.txt`](evidencias/B-10/pruebas-automaticas.txt)):

| Subproyecto | Comando | Resultado |
| --- | --- | --- |
| Backend | `./mvnw verify` | **BUILD FAILURE por una prueba ajena a B-10**: 3546 pruebas unitarias y de controlador, 0 fallos; 486 de integración, 1 fallo y 1 omitida. Falla `ArbitrosIT.directivaSoloVeSuClub` (ver O-2); aislada pasa 7 de 7. Las clases de B-10 pasan todas: `DesignacionControllerTest` (50), `DesignacionServiceTest` (31) y `HistorialDesignacionesIT` (6) |
| Frontend | `npm run lint` | Sin errores |
| Frontend | `npx vitest run --maxWorkers=2` | **116 archivos y 1154 pruebas, 0 fallos**, incluido `HistorialDesignaciones.test.tsx` |

| Criterio | Pruebas que ya lo cubren |
| --- | --- |
| CA-1 | `HistorialDesignacionesIT` «DEC-262: vigente=false y desde/hasta filtran y el total coincide con lo listado»; `DesignacionControllerTest` «GET /arbitros/{id}/designaciones pasa filtros y responde la envoltura con no-store»; `HistorialDesignaciones.test.tsx` «muestra vigente, sin vigencia con su motivo, «Automática» y «Jornada sin publicar»» |
| CA-2 | `HistorialDesignacionesIT` «sustituir al central deja dos filas en el historial del partido…» y «RN-005: retirar un asistente aparece en el historial sin vigencia y con su motivo»; `HistorialDesignaciones.test.tsx` «muestra al actual vigente y al anterior sin vigencia con su motivo, en el orden del backend» |
| CA-3 | `HistorialDesignacionesIT` «el árbitro (PROPIO) ve solo las suyas en jornadas PUBLICADO y recibe 404 con las de otros» |
| CA-4 | El mismo IT; `DesignacionServiceTest` «VAL-024: árbitro fuera de ámbito responde 404 con el mismo mensaje que uno inexistente» y «partido inexistente o sin designaciones visibles responde 404». El ámbito `CLUB` no tiene prueba de integración propia: solo se comprueba en esta corrida |
| CA-5 | `DesignacionControllerTest` «seguridad de GET …/designaciones» y «tamano=0, un rango inválido o vigente no booleano responden 400 VALIDACION»; `DesignacionServiceTest` «orden de errores 400 VALIDACION antes que 403 VAL-015»; `HistorialDesignacionesIT` «DEC-78: ninguna respuesta del historial trae CURP ni quién designó». Que la consulta no se audita solo se comprueba en esta corrida |

## 6. Defectos y observaciones

**Defectos:** ninguno.

**Observaciones:**

- **O-1.** Con la matriz inicial, ningún rol de ámbito `CLUB` tiene `arbitraje.designacion:CONSULTAR`
  (la Directiva recibe `403`), así que el ámbito `CLUB` de DEC-261 solo se usa si la liga configura
  ese permiso para una cuenta de club. Se probó con una asignación hecha para la prueba y funciona
  como dice el contrato. No es un defecto: si el equipo quiere que la Directiva vea el historial de
  los árbitros de su club, es una decisión de la matriz (Apéndice E), no de código.
- **O-2.** En la corrida completa de `./mvnw verify` falla `ArbitrosIT.directivaSoloVeSuClub`: con la
  Comisión (ámbito `LIGA`) espera ver solo los dos árbitros que crea y recibe también los que dejaron
  otras clases `*IT` en el contenedor compartido de Testcontainers. Ejecutada sola pasa 7 de 7. No es
  de B-10 ni bloquea su cierre, pero rompe `verify` en `develop`: conviene un `fix` que filtre la
  aserción por los árbitros creados o que limpie los datos de la clase que los deja.

## 7. Conclusión

B-10 cumple el «Terminado cuando» de B-10.3: el historial se consulta por árbitro y por partido, en
la API y en F-24, con las designaciones vigentes y sin vigencia y el motivo de cada cambio; el
árbitro solo ve lo suyo en jornadas publicadas, y todo lo que queda fuera del ámbito responde `404`
igual que un recurso inexistente. **B-10 puede cerrarse.**
