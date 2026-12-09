# Prueba de aceptación · B-23 Generar el cobro de una multa

| Campo | Valor |
| --- | --- |
| Historia | B-23 (SCRUM-232) · subtarea B-23.2 (SCRUM-478) |
| Requisitos | RF-133, RF-062, RF-093, RF-140, RNF-004, RNF-012, VAL-015, DEC-30 |
| Pantallas | F-31 (`/app/disciplina/expedientes/{id}/resolucion`) y F-33 (`/app/tesoreria`) |
| API | `POST /api/v1/expedientes/{id}/resoluciones` y `GET /api/v1/cobros?tipo=MULTA` |
| Versión probada | `develop` en `ecd2a84` (incluye B-23.1 #278), con las migraciones hasta `20261208110000` |
| Fecha | 2026-12-08 (19:41 a 19:50, hora de Morelia) |
| Ejecutó | Un agente de IA (Claude), a petición de Israel; manejó el navegador y la API con cuentas locales de prueba |
| Resultado global | **Aprobado**: CA-1 y las dos verificaciones (V-1 y V-2). Un defecto menor que no bloquea (D-1, §6) |

**Terminado cuando (SCRUM-478):** evidencia de la resolución con multa y del cobro en la pantalla de tesorería
(F-33). → CA-1: la resolución se emite en F-31 y el cobro aparece en F-33, en «Cobros» y en «Adeudos por club».

Criterio de B-23.1 (SCRUM-477) que la prueba confirma de punta a punta: una resolución con multa crea un cobro
`PENDIENTE` con los cobros de H-29, en la misma transacción y con auditoría.

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | **Local y efímera**: PostgreSQL en Docker (contenedor `siglim-b173`, puerto 6543), base `siglim_b232` con `supabase/pruebas/mock_supabase.sql`, todas las migraciones de `develop` y la semilla de las pruebas B-17.3 y H-28.3 (temporada «Temporada prueba B-17», grupo A con Halcones, Toros, Pumas y Lobos) |
| Autenticación | Servidor local que imita Supabase Auth (`localhost:9999`), con cuentas de prueba que solo existen en esa base |
| Backend | `./mvnw spring-boot:run` de `develop` en `http://localhost:8080`, con `DB_URL`, `SUPABASE_URL` y `SIGLIM_LIGA_ID` apuntando a lo local |
| Frontend | `npm run dev` de `develop` en Vite (`localhost:5173`) |
| Navegador | Panel de navegador de la app de escritorio de Claude, a 1280 px |

**Por qué no el compartido.** Una resolución es inmutable (RF-065), y el cobro y su auditoría no se borran
(RN-005). Resolver a propósito un expediente del proyecto compartido dejaría una multa y un adeudo falsos en la
demo. **El proyecto compartido no se tocó.**

**Cómo se documentan las llamadas.** Con `curl` y el token de la cuenta que corresponde. Las respuestas están
en [`respuestas-api.txt`](evidencias/B-23/respuestas-api.txt) y las lecturas de la base en
[`base-de-datos.txt`](evidencias/B-23/base-de-datos.txt). Los identificadores largos se abrevian (`6154b5dc-…`).

## 2. Cuentas y datos de prueba

| Cuenta | Rol y ámbito | Uso |
| --- | --- | --- |
| **Comisión Disciplinaria** | Comisión Disciplinaria · Liga | Crea los artículos, revisa y resuelve los expedientes (`disciplina.expediente:RESOLVER`) |
| **Tesorero** | Tesorero · Liga | Consulta F-33 (`tesoreria.cobro:CONSULTAR`, toda la liga) |
| **Directiva de Halcones** · **Directiva de Toros** | Directiva de club · Club | Consultan F-33 con el ámbito de su club |
| **Capturista** y **Árbitra** | Capturista · Liga y Árbitro · Propio | Capturan y aprueban la cédula que abre los expedientes |

Artículos creados para la prueba con `POST /articulos` (catálogo de la liga):

| Artículo | Sanción | Sujeto | Monto |
| --- | --- | --- | --- |
| DEMO-M1 | Multa por conducta antideportiva | Jugador | $500.00 |
| DEMO-M2 | Multa por invasión de cancha de la porra | Club | $1,500.00 |

**Cómo se abren los expedientes.** Con el flujo real (H-27.1): la Capturista captura la cédula de **P1 Halcones vs
Toros**, con dos incidencias que abren expediente. La primera es una *Expulsión* (minuto 88) en la que está
involucrada Ana Halcón, jugadora de Halcones. La segunda es una *Riña* (minuto 90) en la que está involucrado
el equipo Toros. Al aprobar la Árbitra, se abren `EXP-2026-0003` y `EXP-2026-0004` con origen `INCIDENCIA`, y la
Comisión inicia su revisión.

**Antes de resolver**, `GET /cobros?tipo=MULTA` (Tesorero) → `200` con `totalElementos: 0`.

## 3. Escenarios

### CA-1 · Resolución con multa y su cobro en Tesorería (RF-133) — **Aprobado** · *Terminado cuando*

**Pasos.**

1. Comisión Disciplinaria: F-31 de `EXP-2026-0003`. Elegir el artículo **DEMO-M1**. La sanción se prellena a
   Ana Halcón Prueba con $500.00 desde el 8 dic 2026. Escribir los fundamentos, pulsar «Revisar y emitir» y
   confirmar con «Emitir resolución».
2. Tesorero: F-33 → pestaña «Cobros» y luego «Adeudos por club».
3. Comprobar en la base el cobro, su sanción y la auditoría.

**Esperado.** El expediente queda `RESUELTO` con la multa `VIGENTE`. En la misma transacción se crea un cobro
`MULTA` `PENDIENTE` por $500.00, cargado al club y al equipo del registro de la jugadora (Club Halcones · Halcones),
con periodo desde el día de la resolución y fecha límite 15 días después (`dias-para-pagar`, **[PROPUESTA]**).
Su concepto no trae datos personales, y la auditoría registra `GENERAR_COBRO` en M-13. El cobro aparece en F-33.

**Obtenido.**

- **F-31.** Muestra la vista previa «Ana Halcón Prueba · Multa de $500.00 · Desde el 8 dic 2026, sin fecha de fin».
  Después de confirmar, aparece «Resolución emitida. El expediente quedó resuelto.» y el expediente pasa a
  **Resuelto** con la sanción «Multa $500.00 · Vigente».
- **F-33, pestaña «Cobros».** Muestra el cobro **«Multa · Expediente EXP-2026-0003 · Art. DEMO-M1»**, con
  destino Halcones (Club Halcones), $500.00 MXN, fecha límite 23 dic 2026, estado **Pendiente** y la acción
  «Registrar pago». Los indicadores dicen «Adeudo total $2,000.00 · 2 cobros por cobrar», porque incluyen la
  multa de V-1.
- **F-33, pestaña «Adeudos por club».** Club Halcones debe $500.00 (Pendiente $500.00, Vencido $0.00). El equipo
  Halcones tiene «1 cobro · $500.00».
- **Base de datos.** El cobro es `MULTA · PENDIENTE · 500.00 · Club Halcones · Halcones · 2026-12-08 →
  2026-12-23`, ligado a la sanción `MULTA` de `EXP-2026-0003`. En la auditoría, `GENERAR_COBRO` (M-13, monto 500,
  fecha límite 2026-12-23) y `RESOLVER_EXPEDIENTE` (M-09, con `efectos.cobrosDeMulta` = id del cobro) tienen la
  misma hora, 19:44:15, porque se escribieron en la misma transacción.

**Evidencia** ·
[`CA1-resolucion-con-multa.png`](evidencias/B-23/CA1-resolucion-con-multa.png) ·
[`CA1-confirmar-emision.png`](evidencias/B-23/CA1-confirmar-emision.png) ·
[`CA1-expediente-resuelto.png`](evidencias/B-23/CA1-expediente-resuelto.png) ·
[`CA1-tesoreria-cobros.png`](evidencias/B-23/CA1-tesoreria-cobros.png) ·
[`CA1-tesoreria-adeudos.png`](evidencias/B-23/CA1-tesoreria-adeudos.png) ·
[`respuestas-api.txt`](evidencias/B-23/respuestas-api.txt) §CA-1 ·
[`base-de-datos.txt`](evidencias/B-23/base-de-datos.txt).

### V-1 · Multa a un club: el cobro va al club, sin equipo (RF-133) — **Aprobado**

**Pasos.** Comisión Disciplinaria: `POST /expedientes/ac24e7b0-…/resoluciones` (`EXP-2026-0004`) con el artículo
DEMO-M2 y la sanción `MULTA` al Club Toros por $1,500.00. Se usó la API porque F-31 solo sanciona a jugadores y
equipos involucrados (O-1).

**Obtenido.** `201`, el expediente queda `RESUELTO` y la sanción `VIGENTE`. El cobro es `MULTA · PENDIENTE · 1500.00 ·
Club Toros`, sin equipo, con el concepto «Multa · Expediente EXP-2026-0004 · Art. DEMO-M2» y la fecha límite
2026-12-23. En F-33 aparece «Club Toros · Cargo al club». En «Adeudos por club» dice «El adeudo está cargado
al club, sin equipos con saldo». También tiene su `GENERAR_COBRO` en la auditoría.

**Evidencia** · [`respuestas-api.txt`](evidencias/B-23/respuestas-api.txt) §V-1 · `CA1-tesoreria-cobros.png`
(primera fila) · `CA1-tesoreria-adeudos.png`.

### V-2 · Cada club ve solo su multa (RF-140, VAL-015) — **Aprobado**

**Pasos.** `GET /cobros?tipo=MULTA` con la Directiva de Halcones y con la de Toros. Entrar a F-33 con la
Directiva de Halcones.

**Obtenido.** La Directiva de Halcones ve un solo cobro (`EXP-2026-0003`, $500.00), y la de Toros, uno solo
(`EXP-2026-0004`, $1,500.00). El Tesorero, con ámbito de liga, ve los dos. En F-33 la Directiva de Halcones
ve «Adeudo total $500.00 · 1 cobro por cobrar», la multa de su jugadora y la acción «Pagar en línea (simulado)»
de H-30. No ve la multa de Toros.

**Evidencia** · [`V2-directiva-halcones.png`](evidencias/B-23/V2-directiva-halcones.png) ·
[`respuestas-api.txt`](evidencias/B-23/respuestas-api.txt) §V-2.

## 4. Pruebas automáticas relacionadas

- `CobroMultaIT` (PostgreSQL):
  - «RF-133: la multa a un jugador crea un cobro MULTA PENDIENTE a su club y equipo, auditado con la resolución»
  - «RF-133: la multa a un club crea su cobro sin equipo con el monto del artículo»
  - «RNF-004: un jugador sin registro en la temporada responde 422 RF-133 y la resolución completa se revierte»
- `CobroMultaServiceTest`:
  - destino por jugador, por equipo y por club;
  - plazo de pago;
  - concepto de hasta 200 caracteres;
  - `GENERAR_COBRO`;
  - `422 RF-133` sin registro.
- `ExpedientesServiceTest`:
  - «RF-133: una multa genera su cobro con la sanción, el sancionado y el monto, y queda en la auditoría»
  - «RF-133: una sanción que no es multa no genera cobro»
  - «RNF-004: si el cobro de la multa falla, la resolución no se audita y la excepción revierte la transacción»

La reversión de la resolución cuando falla el cobro (RNF-004) la cubren `CobroMultaIT` y `ExpedientesServiceTest`.
No se repitió a mano: un jugador alineado siempre tiene un registro en la temporada.

## 5. Observaciones

- **O-1 · Multa a un club solo por la API.** F-31 muestra el artículo DEMO-M2 deshabilitado, con «Sanciona a un
  club; desde aquí solo se sanciona a jugadores y equipos involucrados». Es el diseño de F-31 (H-27.2), no de
  B-23: el backend sí acepta la multa al club de un equipo involucrado, y su cobro se genera igual (V-1).
- **O-2 · Expedientes manuales sin sanción desde F-31.** Para preparar la prueba se crearon primero dos expedientes
  manuales (`EXP-2026-0001` y `EXP-2026-0002`, que quedaron `EN_REVISION` en la base local). F-31 no deja
  sancionar en ellos («Este expediente no viene de una incidencia: no tiene involucrados que sancionar aquí»),
  aunque el contrato permite un sujeto que solo exista en la liga. Por eso la prueba usa expedientes por
  incidencia. Habría que decidir aparte si F-31 debe permitir elegir el sujeto en un expediente manual.
- **O-3 · Los dos [PROPUESTA] de B-23.1 siguen sin confirmar:** a quién se carga la multa de un jugador (al club y
  al equipo de su registro) y el plazo de 15 días. La prueba confirma que el sistema hace lo que proponen, no que
  sean la regla de la Liga.

## 6. Defectos encontrados

- **D-1 · La vista previa de F-31 dice que el cobro no se genera (menor, no bloquea la aceptación).** Al elegir
  un artículo de multa, la vista previa de efectos y la confirmación muestran «Sin efecto automático: Queda
  registrada; el cobro en Tesorería todavía no se genera solo». Desde B-23.1 el cobro **sí** se genera en la
  misma transacción (CA-1). El texto viene de `frontend/src/features/disciplina/expedientes/efectos.ts`, y el
  PR de B-23.1 (#278) ya lo dejó como pendiente («Frontend F-31: quitar el rótulo», DEC-258). **Corrección
  propuesta:** que la multa anuncie un efecto automático, por ejemplo «Se genera un cobro pendiente en
  Tesorería por el monto de la multa, a pagar en 15 días», con su prueba en `efectos.test.ts`. Se ve en
  `CA1-resolucion-con-multa.png` y `CA1-confirmar-emision.png`.

## 7. Conclusión

B-23 cumple su «Terminado cuando»: la resolución con multa emitida en F-31 crea en la misma transacción un cobro
`PENDIENTE` con los cobros de H-29. El cobro aparece en F-33 para el Tesorero y para la Directiva del club
multado, con su monto, su fecha límite y su auditoría. Queda el defecto menor D-1, el texto de la vista previa
de F-31, que conviene corregir antes de cerrar la historia B-23.
