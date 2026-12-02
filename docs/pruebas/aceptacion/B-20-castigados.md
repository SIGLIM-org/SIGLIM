# Prueba de aceptación · B-20 Lista de castigados y publicación de sanciones

| Campo | Valor |
| --- | --- |
| Historia | B-20 (SCRUM-229) · subtarea B-20.3 (SCRUM-473) · Could · Low · 2 SP |
| Requisitos | RF-066, RF-068, RF-145, RNF-012, VAL-015, UI-016, DEC-288, DEC-289 |
| Pantallas | B-02 interna (`/app/disciplina/castigados`) y portal (`/sanciones`) |
| Versión probada | `develop` en `cefdf2d` (incluye B-20.1 #253 y B-20.2 #254), con las migraciones hasta `20261201170000` |
| Fecha | 2026-12-02 (13:54 a 14:12, hora de Morelia) |
| Ejecutó | López Meza Leonardo (Scrum Master y responsable de calidad), con capturas de Claude |
| Resultado global | **Aprobado** (7 de 7 criterios y V-1; V-2 no ejecutable con los datos del compartido y cubierta por pruebas automáticas; sin defectos, 3 observaciones) |

**Terminado cuando (SCRUM-473):** evidencia de la lista, la publicación y la vista pública sin datos
personales. → CA-1, CA-2 y CA-3, y CA-4.

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | Proyecto compartido de Supabase (PostgreSQL 17), migraciones de `develop` aplicadas por la integración de GitHub (DEC-52) |
| Autenticación | Supabase Auth del mismo proyecto, inicio de sesión con correo |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080` |
| Frontend | `npm run dev` en Vite, proxy hacia el backend |
| Navegador | Google Chrome en Windows (Claude in Chrome). Dos sesiones a la vez: **A** en `http://localhost:5173` (Comisión) y **B** en `http://[::1]:5173`, primero **sin sesión** (CA-4) y luego con el Presidente y la Directiva (cada origen guarda su sesión) |
| Vista de 360 px | Un `iframe` de 360 × 780 del mismo origen dentro de la página, porque Chrome no permite una ventana más angosta (como en B-28) |

**Cómo se documentan las llamadas a la API.** Se llaman con `fetch` desde la página, con la sesión de la
cuenta que corresponde (o sin sesión en el portal). Las respuestas se muestran en un panel oscuro
superpuesto («Prueba B-20.3 · …»), escrito con JavaScript solo para la captura; no forma parte de SIGLIM.
Los identificadores largos se abrevian en el texto (`7a7af026-…`).

Ventana de Chrome de 1536 × 695 (sesión A) y 1536 × 639 (sesión B), con zoom CSS al 67 % en las capturas de
escritorio.

Estado inicial del compartido, comprobado en la base el 2 de diciembre:

- Una sola sanción: la de **Miguel Ángel Torres** (jugador de CamiloSextos Lobos, club CamiloSextos,
  categoría Libre Demostración), `SUSPENSION_PARTIDOS` de 1 partido, `VIGENTE`, **sin publicar**, del
  expediente EXP-2026-0001 (H-27.4, artículo `ACEP-H27-1`). Su consentimiento **no** incluye `DIFUSION`.
- EXP-2026-0002 (de B-18, `ABIERTO`) no se toca.

## 2. Cuentas y sanciones de prueba

Las cuentas se identifican por su rol; sus correos y contraseñas no se publican en el repositorio.

| Cuenta | Rol y ámbito | Permisos relevantes | Sesión |
| --- | --- | --- | --- |
| **Comisión Disciplinaria** | Comisión Disciplinaria · Liga | `disciplina.expediente:CONSULTAR` y `:RESOLVER`, `disciplina.catalogo:EDITAR`, `disciplina.sancion:PUBLICAR` | A |
| **Presidente** | Presidente · Liga | Solo `disciplina.expediente:CONSULTAR` (sin `PUBLICAR`) | B |
| **Directiva CamiloSextos** | Directiva de club · Club (CamiloSextos) | `disciplina.expediente:CONSULTAR` en ámbito Club | B |

Sanciones esperadas al terminar la preparación (§3):

| Sanción | Sujeto | Equipo / club / categoría | Difusión | ¿Se publica? |
| --- | --- | --- | --- | --- |
| Miguel Ángel Torres (EXP-2026-0001) | Jugador | CamiloSextos Lobos / CamiloSextos / Libre Demostración | No | Sí (CA-2) → «Jugador (dato reservado)» |
| Andrés Martínez Soto (EXP-2026-0003) | Jugador | Real Patzcuaro Libre / Real Patzcuaro / Libre Demostración | Sí | Sí (CA-3) → «Andrés Martínez» |
| B30 Venados (EXP-2026-0004) | Equipo | B30 Venados / Real Patzcuaro / Veteranos Demostración | — | **No** |
| CamiloSextos (EXP-2026-0005) | Club | — / CamiloSextos / — | — | Sí (CA-3) → «CamiloSextos» |

## 3. Preparación de datos

Hace falta una sanción por cada sujeto y una de cada caso de consentimiento. Torres ya cubre «jugador sin
difusión»; se agregan tres con expedientes manuales de la API de H-27.2.

- **Por qué por API.** F-30 todavía no ofrece el botón para abrir un expediente manual, y F-31 no ofrece
  sujetos en un expediente manual (sus opciones salen de los involucrados de la incidencia, y un manual no
  tiene). La API acepta en un manual cualquier sujeto de la liga (`422 REFERENCIA_INVALIDA` si no existe).
- **Por qué multas.** Una suspensión bloquearía la alineación de Andrés en el partido del 5 de diciembre
  (RF-064, `422 VAL-002` con causa `RF-020`). La multa no impide alinear (`ReglaElegibilidad`, [PROPUESTA]) y
  todavía no genera un cobro (RF-133 no se aplica aún). Para la lista y el portal, el tipo no cambia nada.

| Paso | Sesión y cuenta | Acción | Resultado esperado | Obtenido |
| --- | --- | --- | --- | --- |
| P-1 | A · Comisión | **Disciplina → Catálogos** (`/app/disciplina/catalogos`) → **Nuevo artículo** ×3: `ACEP-B20-1` (Multa, Jugador, monto 200), `ACEP-B20-2` (Multa, Equipo, monto 500) y `ACEP-B20-3` (Multa, Club, monto 1000), los tres **sin** aplicación automática | Los tres artículos quedan activos en el catálogo | Como se esperaba, pero **por la API** (`POST /api/v1/articulos` con la sesión de la Comisión, los mismos datos que el formulario «Nuevo artículo»), para ir más rápido: `201` ×3 (`a138550e-…`, `26213390-…`, `b1801c41-…`); el catálogo los muestra activos, «Multa $200.00 / $500.00 / $1,000.00», «Jugador / Equipo / Club», «Adelante» |
| P-2 | A · Comisión | `fetch` `POST /api/v1/expedientes` ×3 con `temporadaId` = `bae83713-394b-4084-b6d8-63d74a3fd59e` (Temporada 2026–2027) y descripciones «ACEP-B20: multa a jugador con difusión (B-20.3)», «ACEP-B20: multa a equipo (B-20.3)» y «ACEP-B20: multa a club (B-20.3)» | `201` cada uno; nacen **EXP-2026-0003**, **0004** y **0005**, `ABIERTO`, origen `MANUAL` | `201`, `no-store`; EXP-2026-0003 (`ee591937-…`), 0004 (`0248a850-…`) y 0005 (`635a194e-…`), `ABIERTO`, `MANUAL` |
| P-3 | A · Comisión | F-30 de cada expediente → **Iniciar revisión** | Los tres pasan a `EN_REVISION` | Por la API (`POST …/revision`, el mismo servicio que el botón): `200` ×3, `EN_REVISION` |
| P-4 | A · Comisión | `fetch` `POST /api/v1/expedientes/{id}/resoluciones` con `articuloId` del artículo, `fundamentos` de al menos 10 caracteres y una sanción `MULTA`: EXP-2026-0003 con `personaId` = `7a7af026-865a-4bf5-9650-d1c76b08713a` (Andrés Martínez Soto, `JUGADOR`); EXP-2026-0004 con `equipoId` = `32f055e9-a267-4a31-a235-3ea95fb66aec` (B30 Venados, `EQUIPO`); EXP-2026-0005 con `clubId` = `034779f4-069e-4a82-a4af-7baab4efdbf0` (CamiloSextos, `CLUB`). El monto lo fija el artículo | `201` cada uno; expedientes `RESUELTO`; cada uno con su sanción `VIGENTE` y sin publicar | `201` ×3, `RESUELTO`; cada sanción `MULTA`, `VIGENTE`, `publicadaEn: null`, `acciones: ["PUBLICAR"]` |
| P-5 | — (lectura SQL) | `SELECT estado, count(*), count(publicada_en) FROM siglim.sanciones GROUP BY estado` | 4 sanciones `VIGENTE`, 0 con `publicada_en` | `VIGENTE` 4, publicadas 0 |
| P-6 | A · Comisión | **Al cerrar la prueba:** en el catálogo, **Editar** `ACEP-B20-1`, `-2` y `-3` → desmarcar **Activo** | Los tres quedan inactivos (no se borran, RN-005) | Por la API (`PATCH /api/v1/articulos/{id}` con `activo: false`, el mismo servicio que «Editar»): `200` ×3, `activo=false`. Las 3 sanciones siguen vigentes y el portal las sigue mostrando con su artículo |

**Evidencias:** [01](evidencias/B-20/01-estado-inicial.png) estado inicial (1 sanción sin publicar) ·
[02](evidencias/B-20/02-p1-articulos.png) P-1 ·
[03](evidencias/B-20/03-p2-p4-expedientes-api.png) P-2 y P-4 por API ·
[04](evidencias/B-20/04-p5-sanciones-sql.png) P-5.

## 4. Escenarios

### CA-1 · La Comisión ve la lista de castigados con todos los sujetos (RF-066, DEC-288, DEC-289) — **Aprobado**

> Dado que hay sanciones vigentes de jugadores, equipos y clubes, cuando la Comisión abre la lista de
> castigados, entonces ve todas con su contexto, su cumplimiento, su artículo y su estado de publicación.

**Pasos**

1. A · Comisión: **Disciplina → Castigados** (`/app/disciplina/castigados`), sin filtros.
2. Revisar los contadores y cada fila.
3. Filtro **Sujeto** = Equipo; luego **Club** = Real Patzcuaro; luego **Restablecer**.
4. `fetch` `GET /api/v1/sanciones?vigente=true`.

**Resultado esperado**

- «Castigados» es la primera subsección de Disciplina. Título «Lista de castigados» y el enlace **Ver en el
  portal**.
- Contadores: «Sanciones vigentes» **4**; «Publicadas en el portal» **0 de 4**.
- Filtros por omisión: Estado «Vigentes», Publicación «Todas», «Todos los sujetos», «Todas las
  categorías», «Todos los clubes». Las opciones de Categoría (Libre Demostración, Veteranos Demostración) y
  Club (CamiloSextos, Real Patzcuaro) salen del contexto, sin duplicados (DEC-289).
- 4 filas, de la más reciente a la más antigua (`vigenteDesde` descendente), cada una con el folio que
  enlaza a F-30:
  - Andrés Martínez Soto · «Jugador · Real Patzcuaro Libre · Real Patzcuaro» · Multa $200.00 · Cumplimiento «—».
  - B30 Venados · «Equipo · B30 Venados · Real Patzcuaro» · Multa $500.00.
  - CamiloSextos · «Club · CamiloSextos» · Multa $1,000.00.
  - Miguel Ángel Torres · «Jugador · CamiloSextos Lobos · CamiloSextos» · Suspensión por partidos, «1 partido»,
    cumplimiento «0 de 1 partido» con su barra, «Desde …, por partidos», Art. ACEP-H27-1.
- Las 4 con la insignia «Vigente», la insignia «Sin publicar» y el botón **Publicar**.
- Sujeto = Equipo deja solo a B30 Venados; Club = Real Patzcuaro, solo a Venados y a Andrés (el filtro de club
  usa el contexto). **Restablecer** vuelve a las 4.
- API: `200`, `Cache-Control: no-store`, `totalElementos: 4`; cada sanción con `contexto { equipo, club,
  categoria }` (en la del club, `equipo` y `categoria` `null`), `publicadaEn: null` y `acciones: ["PUBLICAR"]`.

**Resultado obtenido:** como se esperaba.

- «Castigados» es la primera subsección de Disciplina; título, descripción y **Ver en el portal**.
- Contadores **4** y **0 de 4**. Opciones derivadas: Categoría «Libre Demostración» y «Veteranos Demostración»;
  Club «CamiloSextos» y «Real Patzcuaro», sin duplicados (antes de la preparación solo había «Libre
  Demostración» y «CamiloSextos», captura 01).
- 4 filas, todas «Vigente», «Sin publicar» y con **Publicar**. Orden: CamiloSextos (EXP-2026-0005), B30 Venados
  (0004), Andrés Martínez Soto (0003) y Miguel Ángel Torres Vega (0001): las tres del 2 de diciembre van por
  creación, la más reciente primero. Las multas muestran «$1,000.00», «$500.00» y «$200.00» con cumplimiento
  «—»; Torres «0 de 1 partido» con su barra y «Desde 1 dic 2026, por partidos». La pantalla interna muestra el
  nombre completo, con segundo apellido.
- Sujeto = Equipo deja solo B30 Venados (`?sujeto=EQUIPO`); Club = Real Patzcuaro deja a B30 Venados y a Andrés;
  **Restablecer** vuelve a las 4.
- API: `200`, `no-store`, `totalElementos: 4`, `totalPaginas: 1`; contextos: club CamiloSextos con `equipo` y
  `categoria` `null`; B30 Venados · Real Patzcuaro · Veteranos Demostración; Andrés · Real Patzcuaro Libre ·
  Real Patzcuaro · Libre Demostración; Torres · CamiloSextos Lobos · CamiloSextos · Libre Demostración. Todas con
  `publicadaEn: null` y `acciones: ["PUBLICAR"]`. Con `sujeto=EQUIPO`, `totalElementos: 1`.

**Evidencias:** [05](evidencias/B-20/05-ca1-lista-cuatro-sujetos.png) ·
[06](evidencias/B-20/06-ca1-filtros-sujeto-club.png) ·
[07](evidencias/B-20/07-ca1-api-sanciones.png).

**Pruebas automáticas relacionadas** · `ExpedientesIT` («RF-066 · DEC-288: contexto de jugador (registro
vigente), equipo y club, y filtros publicada, categoriaId y clubId»), `ExpedientesControllerTest` («RF-066 ·
B-20.1: GET /sanciones pasa publicada, categoriaId y clubId y responde contexto y acciones»),
`PantallaCastigados.test.tsx` («RF-066: por omisión pide las vigentes y muestra contexto, cumplimiento,
artículo y contadores «X de Y»», «DEC-289: las opciones de categoría y club salen del contexto, sin
duplicados ni null y por nombre», «lee los filtros de la URL y cambiar uno quita la página»),
`navegacion.test.ts` («B-20.2: «Castigados» es la primera subsección de Disciplina, con CONSULTAR»).

### CA-2 · La Comisión publica la sanción de un jugador sin consentimiento de difusión (RF-068, RF-145, DEC-288) — **Aprobado**

> Dado una sanción vigente sin publicar de un jugador que no autorizó la difusión, cuando la Comisión la
> publica y confirma, entonces queda publicada sin poder retirarse, el portal la mostrará con el nombre
> reservado y la operación se audita sin datos personales.

**Pasos**

1. A · Comisión, lista de castigados: **Publicar** en la fila de Miguel Ángel Torres.
2. Revisar el modal; **Cancelar**; volver a **Publicar** y ahora confirmar con **Publicar**.
3. Revisar el aviso, la fila y los contadores.
4. Base (lectura): `sanciones` de Torres y `auditoria` con `PUBLICAR_SANCION`.

**Resultado esperado**

- El botón se anuncia como «Publicar la sanción de Miguel Ángel Torres … (EXP-2026-0001)».
- Modal «¿Publicar esta sanción en el portal?» con Sancionado (Torres), Sanción «Suspensión por partidos» y
  Expediente «EXP-2026-0001»; los avisos «Aparecerá en la lista pública de sanciones mientras siga vigente. La
  publicación no se puede retirar.» y «En el portal el nombre aparece como dato reservado si el jugador no
  autorizó la difusión.». El foco inicial está en **Cancelar**, que cierra sin publicar.
- Al confirmar, el modal se cierra y aparece el aviso (`role="status"`, con el foco) «Sanción EXP-2026-0001
  publicada en el portal.».
- La fila muestra la insignia «Publicada» con la fecha y hora y ya no tiene **Publicar**. Contador
  «Publicadas en el portal» **1 de 4**.
- Base: `publicable = true` y `publicada_en` lleno. Un evento `PUBLICAR_SANCION` (M-09, entidad `sanciones`,
  `entidad_id` = la sanción) con motivo «Difusión de la sanción autorizada por la Comisión Disciplinaria» y
  detalle `{folio, tipo, sujeto, temporadaId}` = `{EXP-2026-0001, SUSPENSION_PARTIDOS, JUGADOR, bae83713-…}`,
  sin nombres, CURP ni monto.

**Resultado obtenido:** como se esperaba.

- Modal con Sancionado «Miguel Ángel Torres Vega», «Suspensión por partidos», «EXP-2026-0001» y los dos avisos
  (no se retira; dato reservado). Se confirmó directamente: el paso de **Cancelar** primero y la etiqueta
  accesible del botón no se revisaron en esta corrida (los cubre `PantallaCastigados.test.tsx`).
- Al confirmar: aviso «Sanción EXP-2026-0001 publicada en el portal.» y `document.activeElement` es ese
  `<p role="status">`. La fila muestra «Publicada · 2 dic 2026, 13:57» y ya no tiene botón; contador **1 de 4**.
- Base: `publicable = true`, `publicada_en` 2026-12-02 13:57:58. `auditoria`: `PUBLICAR_SANCION`, M-09,
  `sanciones`, `9d843bdd…`, perfil «Comision Disciplinaria», motivo «Difusión de la sanción autorizada por la
  Comisión Disciplinaria», detalle `{"tipo": "SUSPENSION_PARTIDOS", "folio": "EXP-2026-0001", "sujeto":
  "JUGADOR", "temporadaId": "bae83713-…"}`.

**Evidencias:** [08](evidencias/B-20/08-ca2-modal-jugador.png) ·
[09](evidencias/B-20/09-ca2-publicada-aviso.png) ·
[10](evidencias/B-20/10-ca2-auditoria.png).

**Pruebas automáticas relacionadas** · `ExpedientesServiceTest` («RF-068: publicar bloquea, marca publicable
y publicada_en y audita PUBLICAR_SANCION sin datos personales»), `ExpedientesIT` («RF-068 · DEC-288: la
Comisión publica una sanción vigente; llega a v_publica_sanciones y al portal, y se audita»),
`ExpedientesControllerTest` («RF-068: POST /sanciones/{id}/publicacion responde 200 con la sanción y
no-store; el servicio recibe el id»), `PantallaCastigados.test.tsx` («RF-145: el modal de un jugador avisa
del dato reservado; publica, cierra y anuncia», «RF-068: «Publicar» solo aparece con la acción y una
sanción publicada muestra su insignia»).

### CA-3 · Publica la de un jugador con consentimiento y la de un club; el equipo queda sin publicar (RF-068, DEC-288) — **Aprobado**

> Dado otras sanciones vigentes, cuando la Comisión publica solo algunas, entonces la lista distingue las
> publicadas de las que no, y el filtro de publicación las separa.

**Pasos**

1. A · Comisión: **Publicar** en la fila de Andrés Martínez Soto y confirmar.
2. **Publicar** en la fila de CamiloSextos (club) y confirmar.
3. No publicar B30 Venados.
4. Filtro **Publicación** = «Sin publicar»; luego «Publicadas».

**Resultado esperado**

- El modal de Andrés incluye el aviso del dato reservado (es jugador); el del club **no** lo incluye.
- Avisos «Sanción EXP-2026-0003 publicada en el portal.» y «Sanción EXP-2026-0005 publicada en el portal.».
- Contador «Publicadas en el portal» **3 de 4**.
- «Sin publicar» deja solo a B30 Venados, con **Publicar**; «Publicadas» deja a Torres, Andrés y CamiloSextos,
  con la insignia «Publicada» y sin botón.
- Dos eventos `PUBLICAR_SANCION` más (3 en total).

**Resultado obtenido:** como se esperaba.

- El modal del club (EXP-2026-0005) solo dice que no se puede retirar, sin el aviso del dato reservado; el de
  Andrés (EXP-2026-0003) sí lo incluye.
- Avisos de las dos publicaciones (13:58); contador **3 de 4**; las tres filas con «Publicada» y sin botón.
- «Sin publicar» (`?publicacion=sin-publicar`) deja solo a B30 Venados con **Publicar**. El filtro
  «Publicadas» no se capturó; la tabla completa (captura 12) ya muestra las tres publicadas.
- Base: 3 eventos `PUBLICAR_SANCION` en total.

**Evidencias:** [11](evidencias/B-20/11-ca3-modal-club.png) ·
[12](evidencias/B-20/12-ca3-tres-de-cuatro.png) ·
[13](evidencias/B-20/13-ca3-filtro-sin-publicar.png).

**Pruebas automáticas relacionadas** · `PantallaCastigados.test.tsx` («el modal de un equipo no habla del
dato reservado; un 409 muestra el mensaje del API»), `ExpedientesIT` («RF-066 · DEC-288: contexto de
jugador (registro vigente), equipo y club, y filtros publicada, categoriaId y clubId»).

### CA-4 · El portal sin sesión muestra solo las publicadas y sin datos personales (RF-068, RF-145, RNF-012) — **Aprobado**

> Dado sanciones publicadas y sin publicar, cuando cualquier persona abre el portal de sanciones sin
> iniciar sesión, entonces solo ve las vigentes publicadas, el nombre del jugador solo si autorizó la
> difusión, y ningún dato personal.

**Pasos**

1. B · sin sesión: abrir `/sanciones` (o el enlace **Ver en el portal** de la pantalla interna).
2. Revisar cada fila.
3. `fetch` `GET /api/v1/publico/sanciones` sin token; revisar encabezados y cuerpo.
4. Buscar en el texto de la respuesta: las CURP de Torres y de Andrés, `7a7af026` (persona de Andrés), la
   persona de Torres, `monto`, `folio`, `EXP-2026`, «Soto», «Vega» y «Torres».

**Resultado esperado**

- Título «Sanciones vigentes», sección «Sanciones publicadas» con **3 filas**; B30 Venados no aparece.
- Andrés: «Multa», «Andrés Martínez» con el sujeto «Jugador», «Real Patzcuaro Libre» · «Libre Demostración»,
  «Desde …», Art. ACEP-B20-1.
- CamiloSextos: «Multa», «CamiloSextos» con el sujeto «Club», equipo «Club» y sin categoría, Art. ACEP-B20-3.
- Torres: «Suspensión por partidos» con «1 partido (0 cumplidos)», «Jugador (dato reservado)» (sin la línea
  de sujeto, porque el nombre ya lo dice), «CamiloSextos Lobos» · «Libre Demostración», Art. ACEP-H27-1.
- Ninguna fila muestra monto ni folio. Al pie, el aviso «Solo se publican sanciones vigentes autorizadas por
  la Comisión Disciplinaria.».
- API: `200`, `Cache-Control: max-age=60, public`, un arreglo de 3 elementos con `id`, `tipo`, `sujeto`,
  `sancionado`, `equipo`, `categoria`, `partidos`, `partidosCumplidos`, `vigenteDesde`, `vigenteHasta` y
  `articulo { numero, descripcion }`. Ninguna búsqueda del paso 4 encuentra coincidencias.

> **Caché.** El portal responde con `max-age=60` (DEC-251) y el frontend guarda la consulta 60 s. Si la
> sesión B ya tenía `/sanciones` abierta antes de CA-2 y CA-3, se recarga después de un minuto; si no, puede
> verse una lista anterior. No es un defecto (ver O-2 de B-17).

**Resultado obtenido:** como se esperaba.

- Origen B sin ninguna clave `sb-*` en `localStorage` (sin sesión); botón «Iniciar sesión» en el encabezado.
- 3 filas: «Multa · Andrés Martínez · Jugador · Real Patzcuaro Libre · Libre Demostración · Desde 2 dic 2026 ·
  Art. ACEP-B20-1»; «Multa · CamiloSextos · Club · Club · Art. ACEP-B20-3»; «Suspensión por partidos · 1 partido
  (0 cumplidos) · Jugador (dato reservado) · CamiloSextos Lobos · Libre Demostración · Desde 1 dic 2026 ·
  Art. ACEP-H27-1». B30 Venados no aparece. Al pie: «Solo se publican sanciones vigentes autorizadas por la
  Comisión Disciplinaria. Los nombres de jugadores aparecen solo si su titular autorizó la difusión; nunca se
  publican CURP, folios ni montos.».
- API sin `Authorization`: `200`, `Cache-Control: max-age=60, public`, 3 elementos con los campos esperados.
- Búsqueda (captura 16): «Torres», «Miguel», «Vega», «Soto», «B30 Venados», «EXP-2026», «200.00», «personaId» y
  el patrón de CURP no aparecen ni en la página ni en la API. «monto» y «curp» solo aparecen en la página, dentro
  de la leyenda del pie que dice que no se publican.

**Evidencias:** [14](evidencias/B-20/14-ca4-portal-tres-publicadas.png) ·
[15](evidencias/B-20/15-ca4-api-publica.png) ·
[16](evidencias/B-20/16-ca4-busqueda-datos-personales.png).

**Pruebas automáticas relacionadas** · `PortalControllerTest` («RF-087 · DEC-278: las sanciones traen
sujeto, equipo, artículo y cumplimiento, sin monto, folio ni CURP»), `ExpedientesIT` («RF-068 · DEC-288: la
Comisión publica una sanción vigente; llega a v_publica_sanciones y al portal, y se audita»),
`PortalSanciones.test.tsx` («B-26.2 · RF-087 · DEC-283: tipo, sancionado tal como llega, equipo, partidos,
vigencia y artículo», «B-26.2 · DEC-283: sanción a un club sin equipo ni categoría; partidos solo en
suspensiones»).

### CA-5 · El Presidente consulta la lista sin poder publicar (VAL-015) — **Aprobado**

> Dado una cuenta con permiso de consulta pero sin `disciplina.sancion:PUBLICAR`, cuando abre la lista de
> castigados, entonces ve las sanciones de la liga pero no puede publicar ninguna.

**Pasos**

1. B · Presidente: **Disciplina → Castigados**.
2. `fetch` `GET /api/v1/sanciones?vigente=true` y `POST /api/v1/sanciones/{B30 Venados}/publicacion`.
3. Base: B30 Venados sigue sin `publicada_en` y no hay un `PUBLICAR_SANCION` nuevo.

**Resultado esperado**

- Las mismas 4 filas y contadores **3 de 4** que ve la Comisión; ninguna fila tiene **Publicar**, ni
  siquiera la de B30 Venados.
- `GET`: `200` con `acciones: []` en las 4.
- `POST`: `403`, `codigo` `VAL-015`, «Tu cuenta no tiene el permiso necesario para esta operación.».

**Resultado obtenido:** como se esperaba.

- Cuenta «Presidente Lio» (Presidente del Comité Ejecutivo · Liga): 4 filas, **3 de 4**, columna «Acción» vacía
  (ningún botón en la tabla, ni en B30 Venados).
- `GET`: `200`, `totalElementos: 4`, `acciones: []` en las 4. `POST` sobre B30 Venados: `403`, `VAL-015`,
  «Tu cuenta no tiene el permiso necesario para esta operación.».
- B30 Venados sigue sin publicar y los `PUBLICAR_SANCION` siguen siendo 3.

**Evidencias:** [17](evidencias/B-20/17-ca5-presidente-sin-publicar.png) ·
[18](evidencias/B-20/18-ca5-presidente-api-403.png).

**Pruebas automáticas relacionadas** · `ExpedientesIT` («RF-068: PUBLICAR aparece para la Comisión y no para
el Presidente (CONSULTAR sin PUBLICAR), también en el detalle»), `ExpedientesServiceTest` («VAL-015 · RF-068:
sin PUBLICAR 403 sin leer → inexistente 404 → no VIGENTE 409 → ya publicada 409», «RF-068: PUBLICAR aparece
solo en una sanción vigente sin publicar y con el permiso»), `ExpedientesControllerTest` («RNF-003:
seguridad de POST /api/v1/sanciones/{id}/publicacion»).

### CA-6 · La Directiva solo ve las sanciones de su club y no publica (VAL-024, VAL-015) — **Aprobado**

> Dado una cuenta de Directiva con ámbito en su club, cuando abre la lista de castigados, entonces solo ve
> las sanciones de su club, de sus equipos y de sus jugadores, y no puede publicar.

**Pasos**

1. B · Directiva CamiloSextos: **Disciplina → Castigados**.
2. Revisar las opciones del filtro **Club**.
3. `fetch` `GET /api/v1/sanciones?vigente=true` y `POST /api/v1/sanciones/{CamiloSextos}/publicacion`.

**Resultado esperado**

- **2 filas**: Miguel Ángel Torres (jugador de CamiloSextos Lobos) y el club CamiloSextos, ambas «Publicada»
  y sin **Publicar**. No aparecen Andrés Martínez Soto ni B30 Venados (de Real Patzcuaro).
- Contadores con el mismo ámbito: «Sanciones vigentes» **2**, «Publicadas en el portal» **2 de 2**.
- El filtro Club solo ofrece CamiloSextos.
- `GET`: `200`, `totalElementos: 2`, `acciones: []`. `POST`: `403 VAL-015`.

**Resultado obtenido:** como se esperaba.

- Cuenta «Directiva CamiloSextos» (Directiva de club · CamiloSextos): 2 filas, CamiloSextos (club) y Miguel
  Ángel Torres Vega, ambas «Publicada» y sin botón; contadores **2** y **2 de 2**. Las opciones son Categoría
  «Libre Demostración» y Club «CamiloSextos».
- `GET`: `200`, `totalElementos: 2`, `contexto.club` CamiloSextos y `acciones: []`. `POST` sobre la sanción del
  club: `403 VAL-015`.

**Evidencias:** [19](evidencias/B-20/19-ca6-directiva-su-club.png) ·
[20](evidencias/B-20/20-ca6-directiva-api.png).

**Pruebas automáticas relacionadas** · `ExpedientesIT` («ADR-0007 · VAL-024: la directiva del club del
jugador y el jugador ven la sanción; otro club no ve nada», «RF-068: publicar dos veces o una sanción
CUMPLIDA responde 409 RF-068; la Directiva recibe 403 VAL-015»).

### CA-7 · Vista a 360 px del portal y de la pantalla de castigados (UI-016) — **Aprobado**

> Dado un celular de 360 px, cuando se abren el portal de sanciones y la lista de castigados, entonces
> cada sanción se lee como tarjeta y la página no se desplaza a lo ancho.

**Pasos**

1. B · sin sesión: `iframe` de 360 × 780 con `/sanciones`; medir `scrollWidth` del documento del `iframe`.
2. A · Comisión: `iframe` de 360 × 780 con `/app/disciplina/castigados`; medir `scrollWidth`; abrir el modal
   **Publicar** de B30 Venados y **Cancelar** (no se publica).

**Resultado esperado**

- Portal: las 3 sanciones como tarjetas (tipo, sancionado, «Equipo», «Vigencia», «Artículo»), sin tabla;
  `scrollWidth` 360.
- Castigados: contadores, filtros apilados y cada sanción como tarjeta con sus rótulos (Sanción,
  Cumplimiento, Vigencia, Artículo, Publicación); **Publicar** solo en Venados; `scrollWidth` 360.
- El modal cabe en el ancho, con los botones apilados (**Publicar** arriba, **Cancelar** abajo).

**Resultado obtenido:** como se esperaba.

- En los `iframe` de 360 px: `window.innerWidth` 360, `clientWidth` 345 (la barra vertical ocupa 15 px) y
  `scrollWidth` 345 en el portal y en castigados: sin desplazamiento horizontal.
- Portal: encabezado, botón «Filtros» plegable y las 3 sanciones como tarjetas (tipo, sancionado, Equipo,
  Vigencia, Artículo); la tabla está oculta.
- Castigados: encabezado, contadores, filtros apilados y cada sanción como tarjeta con sus rótulos; las
  publicadas sin botón.
- Modal de B30 Venados: 313 px de ancho, con **Publicar** arriba y **Cancelar** abajo; se canceló y Venados sigue
  sin publicar.

**Evidencias:** [21](evidencias/B-20/21-ca7-portal-360.png) ·
[22](evidencias/B-20/22-ca7-castigados-360.png) ·
[23](evidencias/B-20/23-ca7-modal-360.png).

**Pruebas automáticas relacionadas** · Ninguna mide el ancho; el diseño de tarjetas lo dan las clases
`lg:` de `ListaSanciones` y `xl:` de `TablaCastigados`.

## 5. Verificaciones complementarias

### V-1 · Una sanción publicada no se vuelve a publicar (RF-068, DEC-288) — **Aprobado**

1. A · Comisión: `fetch` `POST /api/v1/sanciones/{Torres}/publicacion`.
2. Base: `publicada_en` de Torres no cambia y no hay un `PUBLICAR_SANCION` nuevo.

**Esperado:** `409`, `codigo` `RF-068`, «La sanción ya está publicada.». En la pantalla no se puede intentar,
porque la fila ya no tiene **Publicar**.

**Obtenido:** como se esperaba. La fila de Torres no tiene botones. `POST` sobre Torres: `409`,
`codigo` `RF-068`, «La sanción ya está publicada.», «Conflicto con el estado actual». Además, sobre un id
inexistente: `404 NO_ENCONTRADO`. `publicada_en` de Torres sigue en 13:57:58 y no hay un evento nuevo.

**Evidencias:** [24](evidencias/B-20/24-v1-ya-publicada-409.png).

**Pruebas automáticas relacionadas** · `ExpedientesServiceTest` («VAL-015 · RF-068: sin PUBLICAR 403 sin
leer → inexistente 404 → no VIGENTE 409 → ya publicada 409»), `ExpedientesIT` («RF-068: publicar dos veces o
una sanción CUMPLIDA responde 409 RF-068; la Directiva recibe 403 VAL-015»), `PantallaCastigados.test.tsx`
(«el modal de un equipo no habla del dato reservado; un 409 muestra el mensaje del API»).

### V-2 · Una sanción no vigente no se publica (RF-068) — **No ejecutable con los datos del compartido**

En el compartido no hay sanciones `CUMPLIDA` ni `REVOCADA`, y la aplicación no tiene todavía un flujo para
producirlas: el cumplimiento de la suspensión de Torres depende de partidos que no se juegan antes de que
venza la subtarea, y los recursos de B-19 no existen aún. Producirlas con SQL alteraría datos de otras
pruebas, así que no se hace.

Lo que sí se revisa:

1. A · Comisión: filtro **Estado** = «Cumplidas o revocadas».

**Esperado:** estado vacío «No hay sanciones cumplidas ni revocadas».

**Obtenido:** como se esperaba: «No hay sanciones cumplidas ni revocadas».

**Evidencias:** [25](evidencias/B-20/25-v2-filtro-no-vigentes.png).

**Pruebas automáticas que cubren el `409`** · `ExpedientesServiceTest` («VAL-015 · RF-068: sin PUBLICAR 403
sin leer → inexistente 404 → no VIGENTE 409 → ya publicada 409»; mensaje «Solo se publican sanciones
vigentes.»), `ExpedientesIT` («RF-068: publicar dos veces o una sanción CUMPLIDA responde 409 RF-068; la
Directiva recibe 403 VAL-015») y, para las acciones vacías de una sanción no vigente, `ExpedientesServiceTest`
(«RF-068: PUBLICAR aparece solo en una sanción vigente sin publicar y con el permiso»).

## 6. Resumen

| Criterio | Resultado |
| --- | --- |
| CA-1 Lista con todos los sujetos | Aprobado |
| CA-2 Publicar jugador sin difusión | Aprobado |
| CA-3 Publicar jugador con difusión y club | Aprobado |
| CA-4 Portal sin datos personales | Aprobado |
| CA-5 Presidente sin publicar | Aprobado |
| CA-6 Directiva solo su club | Aprobado |
| CA-7 Vista a 360 px | Aprobado |
| V-1 Ya publicada | Aprobado |
| V-2 No vigente | No ejecutable (cubierta por pruebas automáticas) |

**Resultado global: aprobado, sin defectos.** SCRUM-473 puede pasar a Finalizado al fusionarse este PR, y
con él B-20 (SCRUM-229).

## 7. Defectos encontrados

Ninguno.

## 8. Observaciones

- **O-1 · Datos que quedan en el compartido:** EXP-2026-0003, 0004 y 0005 (`RESUELTO`, origen `MANUAL`, datos
  `ACEP-B20`), con 3 sanciones `MULTA` vigentes; contando la de Torres, 3 de las 4 sanciones vigentes quedan
  publicadas. Las publicaciones no se retiran (DEC-288). Le sirven a B-26.3 (Israel) para probar el portal de
  sanciones con datos reales. Los artículos `ACEP-B20-1` a `-3` quedan inactivos (P-6).
- **O-2 · El aviso de publicación se queda en pantalla.** «Sanción EXP-2026-0003 publicada en el portal.» sigue
  visible al cambiar los filtros (capturas 13 y 25) hasta recargar la página. Es correcto como mensaje
  `role="status"`, pero puede confundir si ya no se ve la sanción. Sugerencia: limpiarlo al cambiar un filtro.
  Prioridad baja.
- **O-3 · Preparación y cierre por la API.** Los artículos (P-1), el inicio de revisión (P-3) y la desactivación
  (P-6) se hicieron con la API, que usa los mismos servicios que los botones, para acortar la preparación. Los
  expedientes manuales tenían que ir por la API de todas formas (F-30 no los abre y F-31 no ofrece sujetos sin
  incidencia).

## 9. Conclusión

B-20 cumple el «Terminado cuando» de B-20.3:
- **Lista:** la Comisión ve las sanciones vigentes de jugadores, equipos y clubes, con contexto, cumplimiento,
  artículo, filtros y contadores; el Presidente ve lo mismo sin publicar y la Directiva solo lo de su club.
- **Publicación:** se publica con confirmación, el aviso recibe el foco, no se puede retirar ni repetir
  (`409 RF-068`) y se audita sin datos personales; sin el permiso responde `403 VAL-015`.
- **Vista pública:** sin sesión solo salen las vigentes publicadas; el jugador sin consentimiento de difusión
  sale como «Jugador (dato reservado)», el que sí lo dio con nombre y primer apellido, y no hay CURP, folio,
  monto ni segundo apellido. Las dos pantallas se leen a 360 px sin desplazamiento horizontal.
