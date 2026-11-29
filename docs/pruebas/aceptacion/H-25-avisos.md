# Prueba de aceptación · H-25 Recibir avisos dentro de la aplicación

| Campo | Valor |
| --- | --- |
| Historia | H-25 (SCRUM-203) · subtarea H-25.3 (SCRUM-343) · Sprint 4 · Medium · 3 SP |
| Requisitos | RF-142, RF-122, UI-030 (y RF-121, RF-127, RF-043, RF-094 de apoyo) |
| Decisiones | DEC-167 (CURP solo con «Jugador o tutor» en F-12), DEC-170 (envío de la cédula y `CedulaEnviada`), DEC-163 (inicio automático solo en jornadas publicadas), DEC-160 (reprogramar) |
| Pantallas | F-09 (`/app/notificaciones` y panel de la campana), F-25 (detalle del partido), F-26 (captura de cédula), F-12 (usuarios) |
| API | `GET /notificaciones` (cabecera `X-No-Leidas`), `POST /notificaciones/{id}/lectura`; de apoyo `POST /partidos/{id}/transiciones`, `POST /cedulas/{id}/envio` |
| Implementó | Geovani (H-25.1 #196, H-25.2 #211) |
| Versión probada | `develop` en `41e95ce` (28-nov-2026) |
| Fecha | 2026-11-28, de 19:02 a 19:33 |
| Ejecutó | Leonardo López (prueba cruzada, DEC-50), con Claude operando el navegador; Leonardo inició sesión en cada cuenta |
| Resultado global | **Aprobado** (3 de 3 criterios; CA-2 con observación) con **un defecto menor** abierto (D-1) |

H-25 entrega los avisos dentro de la aplicación (M-14): `OyenteAvisos` escucha los eventos de
dominio de otros módulos y, en la **misma transacción** (ADR-0010 §1), escribe un aviso por
destinatario. Los destinatarios se eligen por permiso, nunca por nombre de rol (ADR-0007):

| Evento | Destinatarios | Enlace |
| --- | --- | --- |
| `CedulaEnviada` → `CEDULA_PENDIENTE` | Perfil activo del **árbitro central vigente** (`perfiles.persona_id = arbitros.persona_id`) con `partidos.cedula:APROBAR` y `notificaciones.aviso:CONSULTAR` | `/app/partidos/{id}` |
| `JornadaPublicada` → `PROGRAMACION_PUBLICADA` | Directivas (ámbito `CLUB`) de los clubes que juegan la jornada, con `programacion.jornada:CONSULTAR` | `/app/programacion/jornadas` |
| `CobroVencido` → `COBRO_VENCIDO` | Directiva del club deudor con `tesoreria.cobro:CONSULTAR` | `/app/tesoreria` |

Como H-35.4, la prueba es **manual en el navegador**, con capturas, sobre el Supabase compartido.

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | Supabase compartido (proyecto `SIGLIM`, rama `develop` según DEC-52); H-25 no agrega migración (`siglim.notificaciones` ya existía) |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080`, sobre `develop` en `41e95ce`, con la tarea `siglim.tareas.inicio-partidos` habilitada (valor por defecto, cada minuto): es la que pasó el partido a `EN_CURSO` |
| Frontend | `npm run dev` en `http://localhost:5173` (Vite escucha en `::1`) |
| Navegador | Google Chrome (pantalla 3440 × 1271) con la extensión Claude in Chrome, en un grupo de pestañas propio. Dos orígenes = dos sesiones a la vez: **A** `http://localhost:5173` y **B** `http://[::1]:5173` |
| Medición del CA-3 | En la pestaña B se instaló un registro con `window.fetch` y `visibilitychange` (hora, `X-No-Leidas`, `Cache-Control`, visibilidad); también se leyó `performance.getEntriesByType('resource')`. No cambia el comportamiento de la página |

**Ajuste local (no se sube):** `backend/.env` con
`SIGLIM_CORS_ORIGEN=http://localhost:5173,http://[::1]:5173` (igual que en H-35.4).

## 2. Cuentas y datos de prueba

Las cuentas se identifican por su rol; su correo y contraseña no se publican.

| Cuenta | Rol y ámbito | Uso en la prueba |
| --- | --- | --- |
| **Administrador general** | Administrador general · LIGA | Invita y configura la cuenta del árbitro (F-12) |
| **Programador de pruebas** | Programador de partidos · LIGA (`partidos.partido:CAMBIAR_ESTADO`) | Reprograma el partido P a hoy (F-25) |
| **Capturista de prueba** | Capturista · LIGA (`partidos.cedula:CAPTURAR`) | Abre, captura y envía la cédula de P (F-26) |
| **Árbitro de prueba** (creada en la preparación) | Árbitro · PROPIO, vinculada a la persona «Árbitro Prueba» | CA-1 a CA-3: recibe y abre el aviso de la cédula |
| **Directiva CamiloSextos** | Directiva de club · CLUB CamiloSextos | CA-2 y CA-3 con los avisos `PROGRAMACION_PUBLICADA` que ya tenía |

### Estado inicial (verificado el 28-nov-2026 a las 19:00)

| Dato | Valor |
| --- | --- |
| Cédulas | **0** en toda la base |
| Cuentas de árbitro | **Ninguna**: ningún perfil tenía `persona_id`, así que ningún árbitro podía recibir avisos |
| Árbitros `VALIDADO` | «Árbitro Prueba» (Real Patzcuaro) y «Martín Aguilar» (CamiloSextos), adultos, con CURP |
| Fecha 1 de «Temporada 2026–2027» | `PUBLICADO`: Veteranos sáb 5-dic 12:00 (central Árbitro Prueba), Libre sáb 5-dic 16:00 (central Martín Aguilar) y **Libre dom 6-dic 08:00 CamiloSextos Lobos vs. CamiloSextos Toros** (`9c0a6611…`, central **Árbitro Prueba**), todos `PROGRAMADO` en la Cancha Real Pátzcuaro |
| Registros `ACTIVO` | CamiloSextos Lobos: 1; CamiloSextos Toros: 0; Real Patzcuaro Libre: 4; Real Patzcuaro Águilas: 0 |
| Notificaciones | **3** `PROGRAMACION_PUBLICADA` sin leer, de la publicación de la fecha 1 (18:37:12): **2** de «Directiva CamiloSextos» (jornadas de Libre y de Veteranos) y **1** de «Lio Directiva Real Pascuaro» (Libre; Halcones descansa en Veteranos) |

### Restricciones que fijaron la preparación

1. **La cédula solo se abre con el partido `EN_CURSO`** (`CedulaService.abrir`, RF-046), y a
   `EN_CURSO` solo se llega con la tarea automática cuando llega el `inicio`, en jornada `PUBLICADO`
   (RF-127, DEC-163). No hay forma de capturar antes de la hora del partido.
2. **Solo se designa árbitro a partidos `PROGRAMADO` o `REPROGRAMADO`** (RF-023): los dos partidos
   que ya estaban `EN_CURSO` (H13 Halcones–Toros y Lobos–Toros de la jornada 11) no servían. Los de
   B-30 y H-13 enfrentan a Real Patzcuaro con CamiloSextos y los dos árbitros validados chocan con
   VAL-019.
3. **F-12 pide la CURP solo con el rol «Jugador o tutor»** (DEC-167), aunque `UsuarioService` la
   acepta con cualquier rol. Por eso la cuenta del árbitro se vinculó con un rodeo (P-1 y P-2).

Decisión (Leonardo, 28-nov): se reprogramó **P = CamiloSextos Lobos vs. CamiloSextos Toros**
(dom 6-dic 08:00) a hoy; Toros, sin jugadores, se marcó como **no presentado** (marcador por
default 3-0 de los parámetros vigentes, DEC-24) y se alineó al jugador activo de Lobos. El sábado 5
de la fecha 1 quedó intacto.

### Preparación (no es criterio; se documenta para poder repetirla)

| Paso | Hora | Sesión y cuenta | Acción | Resultado obtenido |
| --- | --- | --- | --- | --- |
| P-1 | 19:03 | A · Administrador | F-12 → «Invitar usuario»: «Árbitro de prueba», correo de la cuenta, rol **Jugador o tutor** (ámbito Propio automático), CURP de «Árbitro Prueba» → «Enviar invitación» | «Invitación enviada a …»; 14 cuentas; la nueva con «Jugador o tutor · Propio» (`PREP-invitacion-arbitro.png`) |
| P-2 | 19:04 | A · Administrador | Panel → «Agregar asignación» **Árbitro · Propio**; «Revocar» **Jugador o tutor** con el motivo «Prueba de aceptación H-25.3: la cuenta es solo de árbitro» | Panel: «Vinculada con su persona», Árbitro **Vigente**, Jugador o tutor **Revocada** (`PREP-cuenta-arbitro-vinculada.png`, Q2) |
| P-3 | 19:05–19:16 | (Leonardo) | Aceptó la invitación desde el correo y fijó la contraseña | — |
| P-4 | 19:17 | A · Programador | F-25 de P → **Reprogramar**: 28/11/2026 19:30, misma cancha, motivo «Prueba de aceptación H-25.3: iniciar el partido para capturar la cédula» | `REPROGRAMADO`, «19:30 – 21:30», central «Árbitro Prueba Uno» vigente (`PREP-partido-reprogramado.png`) |
| P-5 | 19:30 | (tarea de inicio) | — | P en `EN_CURSO` (Q3); historial con 3 cambios |
| P-6 | 19:30–19:31 | A · Capturista | F-26 → «Abrir cédula»; «No se presentó CamiloSextos Toros» → «Guardar marcador»; alinear a Miguel Ángel Torres Vega (playera 10) → «Guardar alineaciones» | Marcador **3-0** «Marcador por default por no presentación · No oficial»; «La cédula tiene lo obligatorio para enviarse a validación.» (`PREP-cedula-no-presentado-3-0.png`) |

## 3. Escenarios

Orden usado para pedir el menor número de cambios de cuenta: **A**: Administrador → Programador →
Capturista; **B**: Directiva CamiloSextos → Árbitro de prueba (3 cambios en total).

### CA-1 · Al confirmar el envío de una cédula, el árbitro designado recibe un aviso — **Aprobado**

> Dada una cédula enviada, cuando se confirma, entonces el árbitro designado recibe un aviso.

**Pasos:**
1. (B · Árbitro, 19:18) F-09 antes del envío: «Estás al día. No tienes avisos sin leer.», campana
   «Avisos, ninguno sin leer».
2. (A · Capturista, 19:31:06) **Enviar a validación**.
3. (B · Árbitro) Campana y F-09, sin recargar.

**Resultado obtenido:**
- F-26 cambió a **«Pendiente de validación»** con «La cédula está pendiente de validación: ya no se
  edita. El árbitro tiene hasta el 30 nov 2026, 19:31 para validarla.»
- La campana del árbitro pasó a **1** en la consulta de las 19:31:31 (`X-No-Leidas: 1`), sin
  recargar. F-09 «Sin leer 1»: **«Cédula pendiente de validación»** — «La cédula de CamiloSextos
  Lobos vs CamiloSextos Toros (jornada 1) espera tu validación antes del 30/11/2026 19:31.» ·
  «Hace un momento · Cédulas y partidos».
- Q1/Q4: la cédula `PENDIENTE_VALIDACION`, 3-0 con no presentado, `enviada_en` 19:31:06.050 y
  `plazo_vence_en` 30-nov 19:31:06 (48 h). **Un solo** aviso `CEDULA_PENDIENTE`, para «Árbitro de
  prueba», con `creada_en` **idéntico** a `enviada_en` (misma transacción, ADR-0010 §1) y enlace
  `/app/partidos/9c0a6611…`. Ninguna otra cuenta lo recibió (ni el Capturista, ni la Comisión de
  Arbitraje, ni las directivas). El texto no lleva nombres de personas ni CURP (RNF-012).

| Evento | Destinatario | Creada | Leída | Enlace |
| --- | --- | --- | --- | --- |
| `PROGRAMACION_PUBLICADA` | Directiva CamiloSextos | 18:37:12 | — | `/app/programacion/jornadas` |
| `PROGRAMACION_PUBLICADA` | Directiva CamiloSextos | 18:37:12 | **19:14:38** | `/app/programacion/jornadas` |
| `PROGRAMACION_PUBLICADA` | Lio Directiva Real Pascuaro | 18:37:12 | — | `/app/programacion/jornadas` |
| `CEDULA_PENDIENTE` | Árbitro de prueba | **19:31:06** | **19:31:58** | `/app/partidos/9c0a6611…` |

**Evidencia:** `CA1-arbitro-antes-sin-avisos.png`, `CA1-cedula-enviada.png`,
`CA1-aviso-arbitro-F09.png`, Q1 (tabla anterior), Q4

### CA-2 · Un aviso, cuando se abre, lleva a la pantalla del trámite y queda leído — **Aprobado con observación**

> Dado un aviso, cuando se abre, entonces lleva a la pantalla del trámite y queda leído.

**Pasos y resultado obtenido:**
1. (B · Directiva CamiloSextos, 19:14) Panel de la campana: «Avisos · 2 sin leer» con dos
   «Programación publicada» (jornada 1 de Libre y de Veteranos) y «Marcar todos como leídos». Abrir
   el de Libre: `POST …/lectura` `200` a las 19:14:38 y la campana bajó a **1** (`X-No-Leidas: 1`,
   19:14:39). Llevó a `/app/programacion/jornadas`, pero F-22 le muestra **«La programación requiere
   permiso de edición»**: la directiva no ve ahí sus partidos (**D-1**).
2. (B · Árbitro, 19:31:58) Abrir «Cédula pendiente de validación» desde F-09: `POST …/lectura`
   `200`, campana a **0** (`X-No-Leidas: 0`, 19:31:59) y la página **F-25** del partido: «CamiloSextos
   Lobos vs. CamiloSextos Toros · En curso», «Árbitros designados: Árbitro central Árbitro Prueba
   Uno» y «Cédula · **Pendiente de validación**». El árbitro no tiene acción para validar: llega con
   H-17 (observación 1).
3. F-09 → «Todos»: el aviso aparece con «Leído» y sin el punto de no leído.
4. Q1: `leida_en` 19:14:38 y 19:31:58 en los dos abiertos; `NULL` en los que no se abrieron.

Por decisión de Leonardo (28-nov), con el destino interino F-25 el criterio se califica **aprobado
con observación**, y el enlace de la Directiva se registra como defecto menor (D-1) sin reprobar el
criterio.

**Evidencia:** `CA2-panel-directiva.png`, `CA2-directiva-destino-sin-permiso.png`,
`CA2-arbitro-F25-destino.png`, `CA2-arbitro-todos-leido.png`, Q1

### CA-3 · El contador de no leídas se actualiza al cargar y cada 60 s mientras la pestaña está visible — **Aprobado**

> El contador de no leídas se actualiza al cargar y cada 60 s mientras la pestaña está visible.

**Resultado obtenido** (pestaña B, `GET /api/v1/notificaciones?pagina=0&tamano=5&leida=false`):

| Hora | Pestaña | Qué pasó | Intervalo | `X-No-Leidas` |
| --- | --- | --- | --- | --- |
| 19:10:55 | visible | Carga de la página (Directiva) | — | 2 (campana «2») |
| 19:11:56 | visible | Consulta periódica | 61 s | — |
| 19:12:57 | visible | Consulta periódica | 61 s | — |
| 19:13:58 | visible | Consulta periódica | 61 s | **2**, `Cache-Control: no-store` |
| 19:05:17 → 19:06:34 | **oculta** 77 s | Ninguna consulta | — | — |
| 19:08:58 → 19:10:10 | **oculta** 72 s | Ninguna consulta | — | — |
| 19:18:53 → 19:31:30 | **oculta** 12 min 37 s (Árbitro) | **Ninguna** consulta, aunque la cédula se envió a las 19:31:06 | — | — |
| 19:31:31 | visible (al volver) | Consulta inmediata al recuperar la pestaña | 1 s | **1** → campana «1» sin recargar |

- Con la pestaña visible la consulta se repite cada **61 s** (`INTERVALO_CONSULTA_MS = 60_000`
  más la duración de la petición).
- Con la pestaña oculta no hay **ninguna** consulta (`refetchIntervalInBackground: false`); al volver
  se consulta en el primer segundo y el contador se pone al día.
- `X-No-Leidas` coincidió siempre con `totalElementos` y con el número de la campana; la respuesta
  lleva `Cache-Control: no-store`.

**Evidencia:** `CA3-campana-directiva-2.png`, tabla anterior (registro de `fetch` y
`visibilitychange` en la pestaña B)

## 4. Consultas de apoyo (SQL Editor de Supabase, solo lectura)

```sql
-- Q1 · Avisos con su destinatario (CA-1 y CA-2)
SELECT n.evento, n.titulo, n.cuerpo, n.enlace, n.creada_en, n.leida_en, pf.nombre_mostrado
  FROM siglim.notificaciones n JOIN siglim.perfiles pf ON pf.id = n.perfil_id
 ORDER BY n.creada_en;

-- Q2 · Cuenta del árbitro: vínculo con la persona y asignaciones (P-1, P-2)
SELECT pf.nombre_mostrado, pf.activo, pf.persona_id = ar.persona_id AS vinculada,
       r.codigo, a.ambito, a.activa, a.revocada_en
  FROM siglim.perfiles pf
  JOIN siglim.arbitros ar ON ar.persona_id = pf.persona_id
  JOIN siglim.asignaciones_rol a ON a.perfil_id = pf.id
  JOIN siglim.roles r ON r.id = a.rol_id
 WHERE ar.id = '46f40a45-a192-49ca-9b3c-7cae855c5be8';

-- Q3 · Partido P: estado, inicio y designación (P-4, P-5)
SELECT p.estado, p.inicio AT TIME ZONE 'America/Mexico_City' AS inicio_local,
       d.funcion, d.vigente
  FROM siglim.partidos p
  LEFT JOIN siglim.designaciones d ON d.partido_id = p.id AND d.vigente
 WHERE p.id = '9c0a6611-9612-47b9-85b1-b369c1cc29ca';

-- Q4 · Cédula de P (CA-1)
SELECT c.estado, c.no_presentado_equipo_id IS NOT NULL AS con_no_presentado,
       c.goles_local, c.goles_visitante, c.enviada_en, c.plazo_vence_en
  FROM siglim.cedulas c
 WHERE c.partido_id = '9c0a6611-9612-47b9-85b1-b369c1cc29ca';
```

Resultados en la corrida:

| Consulta | Resultado |
| --- | --- |
| Q2 | «Árbitro de prueba», activa, **vinculada = true**: `ARBITRO` · `PROPIO` activa; `JUGADOR_TUTOR` · `PROPIO` inactiva, revocada a las 19:04:24 |
| Q3 | `EN_CURSO`, inicio 2026-11-28 19:30, `CENTRAL` vigente |
| Q4 | `PENDIENTE_VALIDACION`, con no presentado, 3-0, `enviada_en` 2026-11-28 19:31:06.050, `plazo_vence_en` 2026-11-30 19:31:06.050 |

## 5. Pruebas automáticas que respaldan los criterios

| Criterio | Pruebas | Resultado |
| --- | --- | --- |
| CA-1 | `NotificacionesIT` (cédula: `avisaAlCentral`, `sinPermisoNoRecibe`, `sinDesignacion`, `exigeTransaccion`; `reversionSinAvisos`) | Pendiente: requiere Docker; correr `./mvnw verify -Dit.test=NotificacionesIT` en local |
| CA-2 | `CampanaAvisos.test.tsx` y `PantallaNotificaciones.test.tsx` («H-25 criterio 2»); `NotificacionesIT` (`marcarLeida`, `ajenoEs404`); `NotificacionControllerTest` | Frontend **en verde**; backend pendiente (igual que CA-1) |
| CA-3 | `CampanaAvisos.test.tsx` («H-25 criterio 3»: cada 60 s visible; oculta no consulta y lo hace al volver); `NotificacionControllerTest#listar` (`X-No-Leidas`) | Frontend **en verde**; backend pendiente |

Frontend: `npx vitest run src/features/notificaciones src/features/partidos/PantallaDetallePartido.test.tsx`
→ **4 archivos, 36 pruebas en verde** (28-nov, sobre `41e95ce`).

## 6. Defectos y observaciones

### Defecto

**D-1 (menor) · El aviso «Programación publicada» lleva a una pantalla que la directiva no puede
usar.** El enlace de `PROGRAMACION_PUBLICADA` es `/app/programacion/jornadas` (F-22), y F-22 muestra
a quien solo tiene `programacion.jornada:CONSULTAR` el estado vacío «La programación requiere
permiso de edición». El aviso se marca como leído, pero la directiva no llega a ver sus partidos.
- **Reproducir:** con «Directiva CamiloSextos», abrir un aviso «Programación publicada».
- **Esperado:** llegar a una vista de consulta de la jornada o de los partidos del club.
- **Corrección sugerida:** apuntar el enlace a una vista de consulta (la jornada publicada o los
  partidos del club) o dejar que F-22 muestre la jornada en solo lectura a quien puede consultarla.
  Los 2 avisos de este tipo que siguen sin leer tienen el enlace guardado en la base.

### Observaciones (no son defectos de H-25)

1. **El enlace del aviso de la cédula lleva a F-25, no a la validación.** H-17 (F-27, F-28) sigue
   «Por hacer» y el plan ya marca «Depende de: H-17». F-25 cumple hoy como pantalla del trámite;
   cuando llegue H-17, el enlace de `CEDULA_PENDIENTE` debe ir a la bandeja o a la validación del
   árbitro.
2. **F-12 no permite vincular una cuenta de árbitro con su persona.** El campo CURP solo aparece con
   «Jugador o tutor» (DEC-167). Sin vínculo, el árbitro no recibe avisos (ni ve «Mis
   designaciones», H-14). Hizo falta el rodeo de P-1 y P-2. Conviene mostrar la CURP también con
   «Árbitro».
3. **No se puede capturar una cédula antes de la hora del partido** (por diseño, RF-127). Para
   pruebas manuales obliga a reprogramar un partido publicado.
4. **F-26 envía la cédula sin confirmación.** «Enviar a validación» la pasa a validación con un solo
   clic, aunque después ya no se edita (solo el texto «Después ya no se edita.»). Es de H-16.
5. **Un partido `REPROGRAMADO` dice «Este estado ya no admite cambios manuales»**, aunque todavía
   no ha empezado. Es la máquina de estados de DEC-23 (H-15); solo se anota.

## 7. Datos que quedan en el compartido

- Cuenta **«Árbitro de prueba»** (`lopezmezaleonardo553+arbitro@gmail.com`), activa, vinculada a la
  persona «Árbitro Prueba», con Árbitro · Propio vigente y Jugador o tutor revocada. Sirve para H-17
  (validación de la cédula).
- Partido **CamiloSextos Lobos vs. CamiloSextos Toros** (fecha 1, Libre) **reprogramado** del dom
  6-dic 08:00 al sáb 28-nov 19:30 y en **`EN_CURSO`**. La fecha 1 de la demostración (T-05) queda con
  2 partidos programados el 5-dic y este en curso.
- **Cédula** de ese partido en `PENDIENTE_VALIDACION` (3-0 por no presentación de Toros, 1
  alineado), con plazo del árbitro hasta el **30-nov 19:31** (RF-124; después queda como plazo
  vencido para la Comisión de Arbitraje, H-17). El partido pasa a `FINALIZADO` cuando se apruebe.
- Avisos: el de la cédula (leído) y los 3 de `PROGRAMACION_PUBLICADA` (uno leído en la prueba; los
  otros 2 sin leer).
- La cuenta «Programador Presidente de pruebas» sigue activa desde H-35.4: desactivarla en F-12.
