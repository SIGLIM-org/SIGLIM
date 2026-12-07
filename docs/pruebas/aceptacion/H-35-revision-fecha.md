# Prueba de aceptación · H-35 Revisar la fecha generada y aprobarla completa

| Campo | Valor |
| --- | --- |
| Historia | H-35 (SCRUM-501) · subtarea H-35.4 (SCRUM-521) · Sprint 4 · Must · 3 SP |
| Requisitos | RF-033, RF-037, RF-040, RF-090, RF-121, UI-009, DD-008 (y RF-023, RF-030, RF-039, RF-042, VAL-007 de apoyo) |
| Decisiones | DEC-175, DEC-180, DEC-181, DEC-188, DEC-189, DEC-193, DEC-217 a DEC-220 |
| Pantallas | F-22 (Programación › Jornadas, vista «Por fecha»), F-23 (revisión de la fecha), F-15 (equipos), F-21 (canchas), F-12 (usuarios) |
| API | `GET /fechas/{id}`, `POST /fechas/{id}/asignacion`, `/verificacion`, `/envio`, `/resolucion`; `POST /jornadas/{id}/partidos` con `emparejamientoId`; `PATCH /jornadas/{id}/partidos/{id}` (ajuste RF-040) |
| Implementó | Geovani (H-35.1 #207, H-35.2 #209, H-35.3 #210) |
| Versión probada | `develop` en `341ac5a` (28-nov-2026) |
| Fecha | 2026-11-28, de 18:22 a 18:38 |
| Ejecutó | Leonardo López (prueba cruzada, DEC-50), con Claude operando el navegador; Leonardo inició sesión en cada cuenta |
| Resultado global | **Aprobado** (6 de 6 criterios de SCRUM-501), sin defectos de H-35 |

H-35 es la parte visible de la programación automática: la fecha que generan H-32 (calendario),
H-33 (cancha y horario) y H-34 (árbitro central) se revisa en F-22 con el formato acordado con el
profesor y se envía y se aprueba **completa**. Por eso, a diferencia de H-33.4 y H-34.3 (backend,
base efímera), esta prueba es **manual en el navegador**, con capturas, sobre el Supabase
compartido (DEC del 25-oct-2026, H-01.4).

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | Supabase compartido (proyecto `SIGLIM`, rama `develop` según DEC-52), con las migraciones hasta `20261126090000` aplicadas |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080`, sobre `develop` en `341ac5a` |
| Frontend | `npm run dev` en `http://localhost:5173` |
| Navegador | Google Chrome (pantalla 3440 × 1215). Dos pestañas con orígenes distintos para tener dos sesiones a la vez: `http://localhost:5173` (Secretario y luego Programador) y `http://[::1]:5173` (Administrador, doble rol y Presidente) |

**Ajuste local para la corrida (no se sube al repositorio):** `backend/.env` con
`SIGLIM_CORS_ORIGEN=http://localhost:5173,http://[::1]:5173`. Sin él, las escrituras desde la
pestaña `[::1]` respondían `403 Invalid CORS request` (las lecturas sí pasaban). La variable ya
acepta una lista separada por comas (`SiglimPropiedades.cors().origenes()`).

F-22 abre la vista **«Por fecha»** cuando la temporada `ACTIVA` tiene fechas del calendario. La
única temporada activa de la liga es **«Temporada 2026–2027»** (RN-058) y ya tenía calendario
(H-32.5), así que la prueba se hizo en ella. Sus datos son de demostración y la fecha publicada
aquí (fecha 1, 5 y 6 de diciembre) sirve después para la demostración del cierre (T-05).

> **Efectos permanentes.** Los bloqueos de cancha no se pueden borrar (RF-029 a RF-031: no hay
> endpoint de eliminación) y, con jornadas en la fecha 1, el calendario de la temporada ya no se
> regenera (RN-020). Todo lo que se creó lleva el motivo «Prueba de aceptación H-35.4».

## 2. Cuentas y datos de prueba

Las cuentas se identifican por su rol; su correo y contraseña no se publican.

| Cuenta | Rol y ámbito | Uso en la prueba |
| --- | --- | --- |
| **Secretario de pruebas** | Secretario de la Liga · LIGA | Alta de los equipos de Veteranos (F-15) |
| **Administrador general** | Administrador general · LIGA | Bloqueos de cancha (F-21) y reactivar la cuenta de doble rol (F-12) |
| **Programador de pruebas** | Programador de partidos · LIGA (`programacion.jornada:CONSULTAR/EDITAR/ENVIAR`, `arbitraje.designacion:AUTOMATICA`) | CA-1 a CA-4: calendario, asignación, «Asignar», ajuste, envío y reenvío |
| **Presidente Lio** | Presidente del Comité Ejecutivo · LIGA (`CONSULTAR`, `APROBAR`), sin otros roles | CA-5: devuelve y aprueba la fecha |
| **Programador Presidente de pruebas** (doble rol) | Programador de partidos **y** Presidente · LIGA | CA-5: con permiso de editar no puede dictaminar |

Estado inicial verificado el 28-nov-2026 a las 08:30 y otra vez a las 18:17:

| Dato | Valor |
| --- | --- |
| Temporada | «Temporada 2026–2027» `ACTIVA`, parámetros v1 (1 vuelta, 08:00–18:00) |
| Categorías | «Libre Demostración» (domingo) y «Veteranos Demostración» (sábado), un «Grupo A» cada una |
| Equipos | Libre / Grupo A: Real Patzcuaro Libre, Real Patzcuaro Águilas, CamiloSextos Toros y CamiloSextos Lobos. Veteranos / Grupo A: **ninguno** |
| Calendario | 3 fechas (7–8, 14–15 y 21–22 nov) y 6 emparejamientos vigentes, solo de Libre; 0 jornadas de fecha |
| Canchas activas | «Cancha Real Pátzcuaro · Demostración» (del club Real Patzcuaro) y «Cancha externa · Demostración»; «Cancha Unidad Deportiva» inactiva |
| Árbitros `VALIDADO` | 2: «Árbitro Prueba» (Real Patzcuaro) y «Martín Aguilar» (CamiloSextos) |
| Otros partidos el 5-dic | 3 partidos `PROGRAMADO` de la «Temporada prueba B-30» (cerrada): Real Pátzcuaro 10:00–12:00, externa 10:00–12:00 y 13:00–15:00 |

Datos creados para la corrida:

| Id | Dato | Para qué |
| --- | --- | --- |
| E | Equipos **«H35 Veteranos Halcones»** (Real Patzcuaro), **«H35 Veteranos Toros»** y **«H35 Veteranos Pumas»** (CamiloSextos) en «Veteranos Demostración / Grupo A» | Grupo impar: cada fecha tiene un partido y un **descanso** (RF-037) |
| C | Calendario de Veteranos y fechas recalculadas desde el **5-dic-2026** | La fecha 1 quedó en **sáb 5 y dom 6 dic** |
| B1 | Bloqueo de «Cancha externa · Demostración», **dom 6-dic 08:00–18:00** | Con B2 deja un solo bloque libre el domingo |
| B2 | Bloqueo de «Cancha Real Pátzcuaro · Demostración», **dom 6-dic 10:00–18:00** | Un partido de Libre queda **sin asignar** con `VAL-007` |
| B3 | Bloqueo de «Cancha Real Pátzcuaro · Demostración», **sáb 5-dic 08:00–10:00**, después de asignar (con el aviso RF-030 confirmado) | Provoca un **conflicto duro** en la verificación (CA-4) |

### Preparación (no es criterio; se documenta para poder repetirla)

1. `develop` local en `341ac5a`; backend reiniciado con el `.env` de la sección 1.
2. **Secretario**, F-15: alta de los tres equipos **E** («Equipo … registrado.» en cada uno).
3. **Administrador**, F-21: bloqueos **B1** y **B2** (`201`), motivo «Prueba de aceptación H-35.4:
   dejar un solo bloque libre el domingo». F-12: «Programador Presidente de pruebas» → «Cuenta
   activa».
4. **Programador**, F-22 → «Generar calendario»: «Solo los que no tienen» (Veteranos / Grupo A),
   «Recalcular desde otra fecha de inicio» = 05/12/2026 → «Calendario generado: 1 grupo · 3 fechas
   en total (0 nuevas) · 1 vuelta». El selector quedó en «Fecha 1 · Sáb 5 y Dom 6 dic · Borrador»
   (`PREP-generar-calendario.png`).

## 3. Escenarios

### CA-1 · Bloques «Categoría – Grupo» con Local vs Visitante, Cancha, Horario y Árbitro, descansos y sin asignar con su causa — **Aprobado**

**Pasos (Programador):** F-22, «Fecha 1» → **Asignar pendientes**.

**Resultado obtenido:**
- «Asignación terminada: 2 partidos asignados · 1 sin asignar · 2 árbitros centrales designados.»
- Encabezado «Fecha 1 · Sáb 5 y Dom 6 dic» con insignia «Borrador» y «2 partidos · 2 jornadas · 1
  sin asignar»; «Sin conflictos. Advertencias que no impiden el envío: 1 sin horario libre.»
- Columnas «Local vs. Visitante», «Cancha», «Horario», «Árbitro» en cada bloque.
- **«Veteranos Demostración – Grupo A»**: H35 Veteranos Toros vs. H35 Veteranos Pumas, «Automático»,
  Cancha Real Pátzcuaro, «Sáb 08:00 – 10:00», Árbitro Prueba; fila **«Descansa: H35 Veteranos
  Halcones»**.
- **«Libre Demostración – Grupo A»**: CamiloSextos Lobos vs. CamiloSextos Toros, «Automático»,
  Cancha Real Pátzcuaro, «Dom 08:00 – 10:00», Árbitro Prueba; fila **«Sin asignar»** Real Patzcuaro
  Águilas vs. Real Patzcuaro Libre con la causa «Sin horario libre el domingo para Libre
  Demostración (bloque de 120 min): 1 franjas libres, 2 partidos» y el botón **Asignar**.
- Los bloques salen ordenados por día (sábado antes que domingo). Los dos árbitros asignados son
  del club contrario al de los equipos (VAL-019).

**Evidencia:** `CA1-asignacion-resumen.png`, `CA1-bloques-fecha.png`

### CA-2 · «Asignar» abre el alta con los equipos precargados y la liga al emparejamiento — **Aprobado**

**Pasos (Programador):** **Asignar** en la fila sin asignar → Cancha e Inicio → **Programar partido**.

**Resultado obtenido:**
- Modal «Asignar partido» con «Los equipos y la localía son los del calendario.», el aviso «No se
  asignó automáticamente: ‹causa›» y los selects de equipo **deshabilitados** con Real Patzcuaro
  Águilas (local) y Real Patzcuaro Libre (visitante).
- Primer intento en «Cancha externa», sáb 14:00: el formulario mostró que la cancha ya estaba
  ocupada por «B30 Pumas vs. B30 Venados» de 13:00 a 15:00 (VAL-003). A las 16:00 en la cancha
  externa apareció la «Advertencia de localía» (B-15, DEC-34), porque el local tiene cancha propia.
  Se eligió **Cancha Real Pátzcuaro, sáb 5-dic 16:00**.
- «Partido asignado. Ya no aparece como sin asignar.»; el bloque de Libre pasó a 2 partidos y el
  encabezado a «3 partidos · 2 jornadas», sin filas sin asignar. El partido manual no lleva insignia
  «Automático» y quedó «Sin árbitro».
- Q1: el emparejamiento Águilas–Libre quedó con `partido_id` = el partido nuevo y
  `asignado_automaticamente = false` (los otros dos, `true`); el descanso, sin partido.

| Categoría | Local | Visitante | Partido | Automático | Inicio (UTC) |
| --- | --- | --- | --- | --- | --- |
| Libre | CamiloSextos Lobos | CamiloSextos Toros | `9c0a6611…` | true | 2026-12-06 14:00 |
| Libre | Real Patzcuaro Águilas | Real Patzcuaro Libre | `0a038f83…` | **false** | 2026-12-05 22:00 |
| Veteranos | H35 Veteranos Halcones | — (descanso) | — | — | — |
| Veteranos | H35 Veteranos Toros | H35 Veteranos Pumas | `f5860083…` | true | 2026-12-05 14:00 |

**Evidencia:** `CA2-modal-asignar.png`, `CA2-asignado.png`, Q1 (tabla anterior)

### CA-3 · El ajuste de cancha u horario usa el flujo con motivo (RF-040) y la fila muestra «Ajustado» — **Aprobado**

**Pasos:**
1. (Administrador) Bloqueo **B3** en la Cancha Real Pátzcuaro, sáb 5-dic 08:00–10:00. Respuesta
   `409` con el aviso «El bloqueo afecta a 1 partido(s), que no se reprogramarán solos.»
   (H35 Veteranos Toros vs H35 Veteranos Pumas) → «Bloquear de todos modos» → `201`.
2. (Programador) **Verificar** → conflicto (ver CA-4).
3. **Ajustar** el partido de Veteranos: inicio a 10:00 sin motivo → «Guardar cambios» queda
   deshabilitado y el campo indica «Obligatorio al cambiar equipos, cancha o inicio. Mínimo 10
   caracteres.». A las 10:00 la cancha estaba ocupada por «B30 Halcones vs. B30 Toros»; se movió a
   **12:00** con el motivo «Cancha bloqueada de 08:00 a 10:00; se mueve a las 12:00».

**Resultado obtenido:** «Partido ajustado. El cambio quedó en el historial y la auditoría.»; la fila
muestra **«Automático» y «Ajustado»** con «Sáb 12:00 – 14:00». Q2: `AJUSTAR_PARTIDO` a las 18:32:04
por el Programador, con ese motivo y `detalle = {"campos": ["inicio"], "jornadaId": "e223ae9b…"}`.

**Evidencia:** `CA4-bloqueo-rf030.png`, `CA3-ajuste-sin-motivo.png`, `CA3-ajustado.png`, Q2

### CA-4 · Enviar la fecha pasa todas sus jornadas a REVISION solo si ninguna tiene conflictos duros — **Aprobado**

**Parte negativa (con B3):** **Verificar** → «1 conflicto por resolver. Ajusta los partidos marcados
en rojo. La fecha no se puede enviar mientras queden conflictos.»; la fila de Veteranos en rojo con
«Cancha no disponible: La cancha «Cancha Real Pátzcuaro · Demostración» tiene un bloqueo del
05/12/2026 08:00 a 05/12/2026 10:00: Prueba de aceptación H-35.4: conflicto para la verificación.»;
**Enviar fecha deshabilitado** (`disabled = true`) con «Resuelve los conflictos marcados para poder
enviar la fecha.».

**Parte positiva (después del ajuste):**
1. **Asignar pendientes** otra vez: «Asignación terminada: 0 partidos asignados · 1 árbitro central
   designado.». El partido manual recibió a Martín Aguilar (DEC-217: «Asignar pendientes» completa
   los árbitros sin tocar los partidos ya asignados ni el ajustado).
2. **Verificar** → «Sin conflictos.».
3. **Enviar fecha** → modal «Enviar la fecha 1 a aprobación: Las 2 jornadas del Sáb 5 y Dom 6 dic,
   con 3 partidos, pasarán juntas a revisión de la Presidencia…» → **Enviar fecha**.

**Resultado obtenido:** «Fecha 1 enviada a aprobación. La Presidencia la revisará completa antes de
publicarla.»; la fecha y los dos bloques con «En revisión»; aviso «La fecha está en revisión de la
Presidencia desde el 28 nov 2026, 18:32. Podrás ajustarla si la devuelve a borrador.»; desaparecen
Asignar pendientes, Regenerar, Verificar, Enviar, Ajustar y Asignar. Q3: las **2** jornadas en
`REVISION`, `enviada_por` = Programador de pruebas y el mismo `enviada_en` (18:32:52.719).

**Evidencia:** `CA4-conflicto-envio-deshabilitado.png`, `CA4-sin-conflictos.png`,
`CA4-confirmar-envio.png`, `CA4-fecha-en-revision.png`, Q3

### CA-5 · El Presidente aprueba o devuelve la fecha completa; quien edita no dictamina; devolver exige observaciones — **Aprobado**

**Resultado obtenido:**
1. **Doble rol** (URL directa de F-23): fecha en solo lectura, «Devolver con observaciones» y
   «Aprobar y publicar» **deshabilitados** y el aviso «Tu cuenta también puede editar la
   programación. Quien programa no puede aprobar ni devolver una fecha: el dictamen corresponde a
   otra persona.».
2. **Presidente**, «Programación por revisar»: «1 pendiente de dictamen», fila **«Fecha completa»
   Fecha 1 · Temporada 2026–2027 · 2 jornadas · 3 partidos · Enviada por Programador de pruebas ·
   28 nov 2026, 18:32». F-23: bloques en solo lectura y resumen (Partidos 3 en 2 jornadas, Canchas
   1, Sin asignar 0, Sin árbitro 0).
3. Devolver con «corto»: «Escribe observaciones de al menos 10 caracteres para devolver la fecha.» y
   no se envía nada.
4. Devolver con «Revisar el horario del partido asignado a mano en sábado»: «Fecha 1 devuelta a
   borrador. El Programador verá tus observaciones.». Q3: las **2** jornadas en `BORRADOR` con esas
   observaciones.
5. **Programador**, F-22: recuadro «La Presidencia devolvió esta fecha» con las observaciones y
   «Corrige lo señalado y vuelve a enviarla a aprobación.»; **Enviar fecha** otra vez (18:36:47).
6. **Presidente** → **Aprobar y publicar** (modal: «Los 3 partidos de la fecha 1 (Sáb 5 y Dom 6 dic)
   aparecerán en el portal público y sus 2 jornadas ya no podrán editarse.», nota vacía):
   «Fecha 1 aprobada y publicada. Los partidos de sus 2 jornadas ya aparecen en el portal.»;
   insignias «Publicado». Q3: las **2** jornadas en `PUBLICADO`, `aprobada_por` = Presidente Lio y
   el mismo `publicada_en` (18:37:12.291).

Q4 · `historial_publicacion` (las dos jornadas cambian en el mismo instante en cada paso):

| Hora | Paso | Quién | Motivo |
| --- | --- | --- | --- |
| 18:32:52 | BORRADOR → REVISION (×2) | Programador de pruebas | — |
| 18:36:16 | REVISION → BORRADOR (×2) | Presidente Lio | Revisar el horario del partido asignado a mano en sábado |
| 18:36:47 | BORRADOR → REVISION (×2) | Programador de pruebas | — |
| 18:37:12 | REVISION → PUBLICADO (×2) | Presidente Lio | — |

Auditoría M-07 de la corrida: `GENERAR_CALENDARIO` 18:29:09, `GENERAR_FECHA` 18:29:22,
`REGISTRAR_PARTIDO` 18:30:29, `AJUSTAR_PARTIDO` 18:32:04, `GENERAR_FECHA` 18:32:25,
`ENVIAR_FECHA_A_APROBACION` 18:32:52, `DEVOLVER_FECHA` 18:36:16 (con el motivo),
`ENVIAR_FECHA_A_APROBACION` 18:36:47 y `APROBAR_FECHA` 18:37:12.

La regla «quien envió no aprueba» y el `403 RF-121` por API quedan cubiertos por `FechaIT` y
`PantallaRevisionFecha.test.tsx`: ninguna cuenta real tiene `ENVIAR` y `APROBAR` sin `EDITAR`, y
el intento del doble rol por API no se ejecutó en esta corrida.

**Evidencia:** `CA5-doble-rol-bloqueado.png`, `CA5-bandeja-fecha-completa.png`,
`CA5-revision-solo-lectura.png`, `CA5-devolucion-sin-observaciones.png`, `CA5-devuelta-borrador.png`,
`CA5-observaciones-programador.png`, `CA5-confirmar-aprobacion.png`, `CA5-fecha-publicada.png`, Q3, Q4

### CA-6 · Al publicar, todas las jornadas aparecen en `v_publica_programacion` — **Aprobado**

**Resultado obtenido (Q5, 5 y 6 de diciembre, hora de Morelia):** los **3** partidos de la fecha 1,
de sus **2** jornadas; el descanso no aparece.

| Temporada | Categoría | Inicio | Local | Visitante | Cancha | Estado |
| --- | --- | --- | --- | --- | --- | --- |
| 2026–2027 | Veteranos Demostración | 05-dic 12:00 | H35 Veteranos Toros | H35 Veteranos Pumas | Cancha Real Pátzcuaro · Demostración | PROGRAMADO |
| 2026–2027 | Libre Demostración | 05-dic 16:00 | Real Patzcuaro Águilas | Real Patzcuaro Libre | Cancha Real Pátzcuaro · Demostración | PROGRAMADO |
| 2026–2027 | Libre Demostración | 06-dic 08:00 | CamiloSextos Lobos | CamiloSextos Toros | Cancha Real Pátzcuaro · Demostración | PROGRAMADO |

La vista también devuelve los 3 partidos de la «Temporada prueba B-30» (cerrada) en esos días; ver
la observación 2.

**Evidencia:** Q5 (tabla anterior)

## 4. Consultas de apoyo (SQL Editor de Supabase, solo lectura)

```sql
-- Fecha 1 de la temporada activa (en la corrida: a8b4ea27-a0cf-467c-911f-aac91daa2973)
SELECT f.id, f.numero, f.dias
  FROM siglim.fechas_programacion f
  JOIN siglim.temporadas t ON t.id = f.temporada_id
 WHERE t.estado = 'ACTIVA' AND f.numero = 1;

-- Q1 · Emparejamientos de la fecha y su partido (CA-2)
SELECT c.nombre AS categoria, l.nombre AS local, v.nombre AS visitante,
       e.partido_id, e.codigo_no_asignado, p.asignado_automaticamente, p.inicio
  FROM siglim.emparejamientos e
  JOIN siglim.grupos g ON g.id = e.grupo_id
  JOIN siglim.categorias_temporada ct ON ct.id = g.categoria_temporada_id
  JOIN siglim.categorias c ON c.id = ct.categoria_id
  JOIN siglim.equipos l ON l.id = e.equipo_local_id
  LEFT JOIN siglim.equipos v ON v.id = e.equipo_visitante_id
  LEFT JOIN siglim.partidos p ON p.id = e.partido_id
 WHERE e.vigente AND e.numero_fecha = 1 AND ct.temporada_id = (
       SELECT id FROM siglim.temporadas WHERE estado = 'ACTIVA')
 ORDER BY c.nombre, l.nombre;

-- Q2 · Auditoría del ajuste (CA-3)
SELECT ocurrido_en, accion, motivo, detalle
  FROM siglim.auditoria
 WHERE accion = 'AJUSTAR_PARTIDO'
 ORDER BY ocurrido_en DESC LIMIT 1;

-- Q3 · Estado de las jornadas de la fecha (CA-4 y CA-5)
SELECT g.nombre AS grupo, j.estado_publicacion, j.enviada_por, j.enviada_en,
       j.aprobada_por, j.publicada_en, j.observaciones
  FROM siglim.jornadas j JOIN siglim.grupos g ON g.id = j.grupo_id
 WHERE j.fecha_id = :fecha;

-- Q4 · Historial de publicación de las jornadas de la fecha (CA-5)
SELECT h.entidad_id AS jornada_id, h.estado_anterior, h.estado_nuevo, h.motivo,
       h.cambiado_por, h.cambiado_en
  FROM siglim.historial_publicacion h
  JOIN siglim.jornadas j ON j.id = h.entidad_id
 WHERE j.fecha_id = :fecha
 ORDER BY h.cambiado_en;

-- Q5 · Portal público (CA-6)
SELECT temporada, categoria, grupo, jornada, inicio, equipo_local, equipo_visitante, cancha, estado
  FROM siglim.v_publica_programacion
 WHERE (inicio AT TIME ZONE 'America/Mexico_City')::date BETWEEN DATE '2026-12-05' AND DATE '2026-12-06'
 ORDER BY inicio;
```

## 5. Pruebas automáticas que respaldan los criterios

| Criterio | Pruebas |
| --- | --- |
| CA-1 | `ProgramacionFechas.test.tsx` (vista por fecha), `FechaFlujoIT#deCalendarioAPortal` |
| CA-2 | `ProgramacionFechas.test.tsx` («Asignar» con `emparejamientoId`), `FechaFlujoIT` |
| CA-3 | `ProgramacionFechas.test.tsx` (ajuste), `JornadaServiceTest` (RF-040) |
| CA-4 | `ProgramacionFechas.test.tsx` (envío deshabilitado con conflictos), `FechaIT`, `FechaServiceTest` |
| CA-5 | `PantallaRevisionFecha.test.tsx`, `FechaIT` (`403 RF-121`, `400 RF-121`), `FechaFlujoIT` |
| CA-6 | `FechaFlujoIT#deCalendarioAPortal` (portal) |

## 6. Defectos y observaciones

Sin defectos de H-35. Observaciones (no son defectos de esta historia):

1. **El portal público todavía no muestra la programación.** La página `/` (F-01) sigue con
   «Aún no hay programación publicada», porque es el marcador que H-19.2 sustituirá por
   `GET /api/v1/publico/programacion` (ver el JavaDoc de `PortalProgramacion.tsx`). CA-6 se
   comprobó en `v_publica_programacion`, que es lo que pide el criterio.
2. **`v_publica_programacion` incluye partidos de una temporada cerrada.** En el 5-dic aparecen 3
   partidos `PROGRAMADO` de la «Temporada prueba B-30» (`CERRADA`). Conviene revisarlo en H-19
   (filtrar por temporada `ACTIVA` en el endpoint público) o cancelar esos partidos de prueba.
   Esos mismos partidos ocuparon canchas el 5-dic y obligaron a mover horarios en CA-2 y CA-3.
3. **Al aprobar sin nota se vacía `jornadas.observaciones`.** F-23 deja de mostrar «Observaciones de
   la última devolución» después de publicar; la devolución se conserva en `historial_publicacion`
   y en la auditoría (igual que en H-13.3).
4. **Texto «1 franjas libres».** La causa de `VAL-007` no concuerda en singular (H-33).
5. **CORS en desarrollo.** Para usar dos sesiones a la vez hizo falta agregar `http://[::1]:5173`
   al `SIGLIM_CORS_ORIGEN` local. Se puede anotar en `backend/.env.example` como opción para
   pruebas con dos cuentas.

## 7. Datos que quedan en el compartido

- Equipos «H35 Veteranos Halcones», «H35 Veteranos Toros» y «H35 Veteranos Pumas» (`ACTIVO`) en
  «Veteranos Demostración / Grupo A» de «Temporada 2026–2027».
- Calendario completo (2 de 2 grupos, 3 fechas, 1 vuelta) con las fechas en 5–6, 12–13 y 19–20 dic.
- **Fecha 1 `PUBLICADO`** (2 jornadas, 3 partidos): Veteranos sáb 12:00, Libre sáb 16:00 y dom
  08:00, todos en la Cancha Real Pátzcuaro y con árbitro central. Ya no se puede regenerar el
  calendario (RN-020). Las fechas 2 y 3 siguen en `BORRADOR`, sin asignar.
- Bloqueos permanentes: B1 (externa, dom 6-dic 08:00–18:00), B2 (Real Pátzcuaro, dom 6-dic
  10:00–18:00) y B3 (Real Pátzcuaro, sáb 5-dic 08:00–10:00).
- Cuenta «Programador Presidente de pruebas» **activa**: se desactiva otra vez desde F-12 con el
  Administrador.
