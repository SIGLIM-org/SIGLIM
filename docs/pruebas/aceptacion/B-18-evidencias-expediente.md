# Prueba de aceptación · B-18 Adjuntar evidencias al expediente

| Campo | Valor |
| --- | --- |
| Historia | B-18 (SCRUM-227) · subtarea B-18.3 (SCRUM-467) |
| Requisitos | RF-059, RF-057 (solo preparación), RF-003, RNF-018, VAL-015, VAL-024, RF-093 |
| Pantallas | F-30 (detalle del expediente, sección «Evidencias» y visor seguro) |
| Versión probada | `develop` en `15733d9`, con las migraciones hasta `20261201090000` |
| Fecha | 2026-12-01 (18:16 a 18:32, hora de Morelia) |
| Ejecutó | López Meza Leonardo (Scrum Master y responsable de calidad), con capturas de Claude |
| Resultado global | **Aprobado** (4 de 4 criterios y 2 de 2 verificaciones complementarias, sin defectos; 2 observaciones) |

**Terminado cuando (SCRUM-467):** evidencia de la carga, del rechazo por tipo o tamaño y del enlace
que expira. → CA-1, CA-2, CA-3 y CA-4.

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | Proyecto compartido de Supabase (PostgreSQL 17), migraciones de `develop` aplicadas por la integración de GitHub (DEC-52) |
| Autenticación | Supabase Auth del mismo proyecto, inicio de sesión con correo |
| Almacenamiento | Bucket privado de S3 `siglim-documentos-dev-itm26` (us-east-2), carpeta `evidencias` (ADR-0013) |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080`; `spring.servlet.multipart.max-file-size: 5MB`, `max-request-size: 6MB`, `siglim.almacenamiento.vigencia-enlace: 60s` y `tamano-maximo: 5MB` |
| Frontend | `npm run dev` en Vite, proxy hacia el backend |
| Navegador | Google Chrome en Windows (Claude in Chrome), ventana de 1536 × 695 con zoom CSS al 67 % en las capturas de F-30. Dos sesiones a la vez: **A** en `http://localhost:5173` y **B** en `http://[::1]:5173` (cada origen guarda su sesión) |

Estado inicial del compartido, comprobado en la base antes de la corrida:

- Un solo expediente: **EXP-2026-0001** (`604e0f2b-9bb1-43ca-aaba-a0e88215002a`), `RESUELTO`, origen
  `INCIDENCIA`, de la Temporada 2026–2027 (`ACTIVA`). Lo dejó H-27.4.
- 0 documentos ligados a un expediente (ninguna evidencia).
- Ningún partido `EN_CURSO` tiene jugadores elegibles para abrir otro expediente desde una cédula (ver §3).

## 2. Cuentas y archivos de prueba

Las cuentas se identifican por su rol; sus correos y contraseñas no se publican en el repositorio.

| Cuenta | Rol y ámbito | Permisos relevantes | Sesión |
| --- | --- | --- | --- |
| **Comisión Disciplinaria** | Comisión Disciplinaria · Liga (creada en H-27.4) | `disciplina.expediente:CONSULTAR` y `:RESOLVER` | A |
| **Directiva CamiloSextos** | Directiva de club · Club (CamiloSextos) | `disciplina.expediente:CONSULTAR` en ámbito Club | B |

Archivos (fuera del repositorio, no se suben a git):

| Archivo | Tamaño | Contenido real | Uso |
| --- | --- | --- | --- |
| `B18-informe-arbitral-valido.pdf` | 623 B | PDF 1.4 (`%PDF-`) | Carga válida (PDF) y V-2 |
| `B18-evidencia-valida.png` | 15 162 B | PNG 1280 × 720 | Carga válida (imagen) y CA-4 |
| `B18-tipo-no-permitido.pdf` | 119 B | Texto ASCII con extensión `.pdf` | Rechazo por firma binaria en el servidor (415) |
| `B18-tipo-no-permitido.gif` | 6 161 B | GIF89a | Rechazo por tipo en el navegador |
| `B18-demasiado-grande-6MB.pdf` | 6 292 077 B | PDF | Rechazo por tamaño en el navegador |
| `B18-limite-5_5MB.pdf` | 5 767 168 B | PDF (`%PDF-` + relleno) | Rechazo por tamaño en el servidor (413) |

**Por qué hay dos archivos grandes.** F-30 valida en el navegador el tamaño y el tipo declarado antes de
enviar (`validarArchivoDocumento`, DEC-112), así que el de 6 MB nunca llega al backend. Además supera
`max-request-size` (6 291 456 B) y Tomcat podría cortar la conexión en lugar de responder. Para
comprobar el `413` del servidor se usa uno de 5.5 MB, enviado con `fetch` desde la página con la sesión
de la Comisión. Ese archivo se armó en la página con la misma estructura que el de la carpeta
(encabezado `%PDF-1.4`, relleno y `%%EOF`, 5 767 168 B), porque la herramienta de carga de Claude in
Chrome no admite más de 3.8 MB; el de 6 MB lo eligió Leonardo con el selector de archivos.

**Cómo se documentan las llamadas a la API.** Las respuestas se muestran en un panel oscuro superpuesto a
la página («Prueba B-18.3 · …»), escrito con JavaScript solo para la captura; no forma parte de SIGLIM.
Los identificadores largos se abrevian (`fa2d0591-…`).

## 3. Preparación de datos

Las evidencias solo se cargan con el expediente `ABIERTO`, `EN_REVISION` o `EN_RECURSO` (RF-059). EXP-2026-0001
está `RESUELTO`, así que sirve para el rechazo por estado (V-2), no para la carga válida. Abrir otro
expediente desde una cédula no es posible en el compartido:

- H13 Halcones vs H13 Toros está `EN_CURSO`, pero sus equipos no tienen jugadores activos.
- P2 de H-27.4 (Lobos vs Toros, 25 nov) está `EN_CAPTURA`, pero Torres no es elegible (sanción vigente,
  RF-020) y Toros no tiene jugadores.
- Real Patzcuaro Águilas vs Libre sí tiene jugadores, pero está `PROGRAMADO` para el 5 dic 2026, 16:00, y
  no pasa a `EN_CURSO` antes (RF-127), después de que vence la subtarea.

Por eso se abre un **expediente manual** con la API de H-27.2 (RF-057), que F-30 todavía no ofrece como
botón. Se llama con `fetch` desde la página, con la sesión de la Comisión (decisión de Leonardo).

| Paso | Sesión y cuenta | Acción | Resultado esperado | Obtenido |
| --- | --- | --- | --- | --- |
| P-1 | A · Comisión | `POST /api/v1/expedientes` con `temporadaId` = Temporada 2026–2027 (`bae83713-394b-4084-b6d8-63d74a3fd59e`) y descripción «ACEP-B18: expediente de prueba de evidencias (B-18.3)» | `201`; nace **EXP-2026-0002**, `ABIERTO`, origen `MANUAL` | `201`, `no-store`; EXP-2026-0002 (`fa2d0591-3ffb-458f-a87e-220be6acba38`), `ABIERTO`, `MANUAL`; auditado `ABRIR_EXPEDIENTE` |
| P-2 | A · Comisión | Abrir EXP-2026-0002 en **Disciplina → Expedientes** | F-30 muestra «Evidencias» vacía con el botón **Agregar evidencia** | Como se esperaba |

EXP-2026-0002 queda `ABIERTO` con sus 2 evidencias como dato de prueba; no se resuelve ni se borra
(sirve para B-19.3 y B-22.3 si hace falta un expediente sin resolver).

**Evidencias:** [01](../../../evidencias/B-18/01-estado-inicial-expedientes.png) estado inicial (0 abiertos, 1 resuelto) ·
[02](../../../evidencias/B-18/02-p1-expediente-manual-api.png) P-1 por API ·
[03](../../../evidencias/B-18/03-p2-exp-0002-sin-evidencias.png) P-2.

## 4. Escenarios

### CA-1 · La Comisión carga evidencias válidas al expediente abierto (RF-059, RF-093) — **Aprobado**

> Dado un expediente abierto, cuando la Comisión carga un PDF o una imagen permitidos, entonces la
> evidencia queda guardada en el almacenamiento privado y aparece en la lista del expediente.

**Pasos**

1. A · Comisión, F-30 de EXP-2026-0002: **Agregar evidencia** → elegir `B18-informe-arbitral-valido.pdf` →
   revisar la vista previa → **Subir**.
2. Repetir con `B18-evidencia-valida.png`.
3. Base (lectura): `documentos` del expediente y `auditoria` con `CARGAR_EVIDENCIA`.

**Resultado esperado**

- Aviso «Evidencia agregada al expediente.» tras cada carga.
- Lista con «Evidencia 1 · PDF · 1 KB» y «Evidencia 2 · Fotografía · 15 KB», fecha y «Cargada por Comision
  Disciplinaria».
- Dos filas en `documentos` con `expediente_id` = EXP-2026-0002, `tipo_mime` `application/pdf` e `image/png`
  (detectados por firma), `tamano_bytes` 623 y 15 162, y `s3_clave` en la carpeta `evidencias`.
- Dos eventos `CARGAR_EVIDENCIA` (M-09) sin URL, clave ni nombre de archivo en el detalle.

**Resultado obtenido:** como se esperaba.

- La vista previa mostró el nombre y «1 KB» del PDF, y la miniatura del PNG; tras **Subir** apareció el
  aviso y el contador de la sección pasó a 1 y luego a 2.
- `documentos`: `5cbb40b9…` (`EVIDENCIA`, `application/pdf`, 623 B) y `00e632e5…` (`EVIDENCIA`, `image/png`,
  15 162 B), ambos en `siglim-documentos-dev-itm26` con clave `liga/<liga>/evidencias/<expediente>/<documento>.<ext>`.
- `auditoria`: dos `CARGAR_EVIDENCIA` a nombre de la Comisión, con detalle `{expedienteId, tipoMime, tamanoBytes}`.

**Evidencias:** [04](../../../evidencias/B-18/04-ca1-pdf-vista-previa.png) ·
[05](../../../evidencias/B-18/05-ca1-pdf-cargado.png) ·
[06](../../../evidencias/B-18/06-ca1-png-vista-previa.png) ·
[07](../../../evidencias/B-18/07-ca1-lista-dos-evidencias.png).

### CA-2 · Se rechaza un archivo de tipo no permitido (RF-059, ADR-0013) — **Aprobado**

> Cuando el archivo no es JPEG, PNG, WebP o PDF, entonces no se guarda y se explica el motivo.

**Pasos**

1. A · Comisión, F-30 de EXP-2026-0002: **Agregar evidencia** → `B18-tipo-no-permitido.pdf` (texto con
   extensión `.pdf`) → **Subir**.
2. **Cambiar archivo** → `B18-tipo-no-permitido.gif`.
3. Base: contar los documentos del expediente.

**Resultado esperado**

- Paso 1: el navegador lo deja pasar (tipo declarado `application/pdf`), el backend lo revisa por **firma
  binaria** y responde `415 TIPO_ARCHIVO_NO_PERMITIDO`; el mensaje aparece junto al archivo.
- Paso 2: el navegador lo rechaza antes de enviar: «El archivo debe ser JPEG, PNG, WebP o PDF.» No hay
  petición al backend.
- Siguen 2 documentos; no hay objeto nuevo en S3.

**Resultado obtenido:** como se esperaba.

- Paso 1: F-30 mostró **Subir** (sin error local) y, al enviar, «El tipo de archivo no está permitido. Usa
  JPG, PNG, WebP o PDF.» junto al archivo. La respuesta que recibió F-30 fue `415`, `application/problem+json`,
  `codigo` `TIPO_ARCHIVO_NO_PERMITIDO`, `Cache-Control: no-store`.
- Paso 2: «El archivo debe ser JPEG, PNG, WebP o PDF.»; **Subir** desaparece y no salió ninguna petición
  (se registraron las llamadas a `/evidencias` de la página). El `accept` del input limita el selector a
  `image/jpeg,image/png,image/webp,application/pdf`.
- Siguen 2 documentos y 2 `CARGAR_EVIDENCIA`.

**Evidencias:** [08](../../../evidencias/B-18/08-ca2-pdf-falso-elegido.png) ·
[09](../../../evidencias/B-18/09-ca2-415-interfaz.png) ·
[10](../../../evidencias/B-18/10-ca2-415-respuesta.png) ·
[11](../../../evidencias/B-18/11-ca2-gif-rechazo-navegador.png).

### CA-3 · Se rechaza un archivo de más de 5 MB (RF-059, convenciones de API §7) — **Aprobado**

> Cuando el archivo supera 5 MB, entonces no se guarda y se explica el límite.

**Pasos**

1. A · Comisión, F-30 de EXP-2026-0002: **Agregar evidencia** → `B18-demasiado-grande-6MB.pdf`.
2. Desde la página, `fetch` `POST /api/v1/expedientes/{EXP-2026-0002}/evidencias` con `B18-limite-5_5MB.pdf`
   en la parte `archivo`.
3. Base: contar los documentos del expediente.

**Resultado esperado**

- Paso 1: «El archivo pesa más de 5 MB. Elige uno más ligero…»; el botón **Subir** no aparece.
- Paso 2: `413 ARCHIVO_DEMASIADO_GRANDE` en formato *problem details*, con `Cache-Control: no-store`.
- Siguen 2 documentos.

**Resultado obtenido:** como se esperaba.

- Paso 1: «El archivo pesa más de 5 MB. Elige uno más ligero o toma la foto con menor resolución.»; sin
  **Subir** y sin petición al backend.
- Paso 2: `413`, `application/problem+json`, `codigo` `ARCHIVO_DEMASIADO_GRANDE`, título «Archivo demasiado
  grande», detalle «El archivo supera el tamaño permitido.» (ver O-2).
- Siguen 2 documentos.

**Evidencias:** [12](../../../evidencias/B-18/12-ca3-6mb-rechazo-navegador.png) ·
[13](../../../evidencias/B-18/13-ca3-413-servidor.png).

### CA-4 · El enlace de la evidencia es temporal y expira a los 60 s (RNF-018, ADR-0013) — **Aprobado**

> Cuando la Comisión abre una evidencia, entonces la ve con un enlace prefirmado de 60 s que, al vencer,
> ya no da acceso al archivo.

**Pasos**

1. A · Comisión, F-30 de EXP-2026-0002: **Ver** la Evidencia 2 (imagen). Anotar la cuenta regresiva.
2. Esperar a que la cuenta llegue a 0 en el visor.
3. Abrir la URL prefirmada después de vencer, en la misma pestaña.
4. En el visor, **Ver de nuevo** (con otro enlace ya vencido).
5. Base: eventos `CONSULTAR_EVIDENCIA`.

> Ajuste respecto al plan: en lugar de **Abrir en otra pestaña** y recargar (esa pestaña queda fuera del
> control de Claude in Chrome), la URL vencida se abrió en la pestaña del visor con `location.href`. El
> efecto es el mismo: pedir el objeto a S3 con la firma ya vencida.

**Resultado esperado**

- Paso 1: la imagen se ve y el visor muestra «Enlace temporal: vence en 0:5x».
- Paso 2: «Enlace vencido»; **Abrir en otra pestaña** queda deshabilitado.
- Paso 3: S3 responde `AccessDenied` con «Request has expired». En la captura no aparece la barra de
  direcciones, porque la URL prefirmada lleva el identificador de la llave de acceso.
- Paso 4: se pide un enlace nuevo con otros 60 s.
- Un evento `CONSULTAR_EVIDENCIA` por cada enlace pedido, sin la URL en el detalle.

**Resultado obtenido:** como se esperaba.

- Paso 1: `GET …/evidencias/{id}/enlace` → `200`, `Cache-Control: no-store`, cuerpo `{url, expiraEn}`. La
  URL es de `siglim-documentos-dev-itm26.s3.us-east-2.amazonaws.com` con `X-Amz-Expires=60`; `expiraEn`
  00:24:16.7Z para un pedido a las 00:23:16.9Z (60 s). La imagen cargó (1280 px) y el visor mostró
  «vence en 0:56».
- Paso 2: a las 00:24:18Z el visor mostró «Enlace vencido», el aviso «El enlace venció. Por seguridad dura un
  minuto; pide otro para seguir viendo la evidencia.» y **Abrir en otra pestaña** con `aria-disabled`.
- Paso 3: S3 respondió `<Code>AccessDenied</Code> <Message>Request has expired</Message>`,
  `X-Amz-Expires` 60, `Expires` 2026-12-02T00:24:16Z, `ServerTime` 2026-12-02T00:24:31Z. La captura la tomó
  Leonardo (la pestaña de S3 pedía un permiso aparte de la extensión) y se recortó al documento XML.
- Paso 4: con otro enlace vencido (00:31:24Z), **Ver de nuevo** pidió uno nuevo (`200`, vence 00:32:31Z) y
  el visor volvió a mostrar la imagen con «vence en 0:53».
- `auditoria`: 3 `CONSULTAR_EVIDENCIA` (00:23:14, 00:30:22 y 00:31:29), uno por enlace, con detalle
  `{expedienteId}` y sin la URL.

**Evidencias:** [14](../../../evidencias/B-18/14-ca4-visor-enlace-vigente.png) ·
[15](../../../evidencias/B-18/15-ca4-visor-enlace-vencido.png) ·
[16](../../../evidencias/B-18/16-ca4-s3-request-expired.png) ·
[17](../../../evidencias/B-18/17-ca4-ver-de-nuevo.png).

## 5. Verificaciones complementarias

### V-1 · Solo el ámbito Liga ve las evidencias (VAL-024, [PROPUESTA] de B-18.1) — **Aprobado**

1. B · Directiva CamiloSextos: abrir F-30 de EXP-2026-0001 (involucra a un jugador de CamiloSextos Lobos,
   así que la Directiva sí ve el expediente).
2. Desde la página, `fetch` a las evidencias de EXP-2026-0001 y EXP-2026-0002 y al enlace de la Evidencia 2.

**Esperado:** el detalle del expediente se ve, pero las evidencias responden `404`; el enlace también
responde `404`.

**Obtenido:** `GET /expedientes/{EXP-2026-0001}` → `200`; `GET …/evidencias` de EXP-2026-0001 y de
EXP-2026-0002 → `404 NO_ENCONTRADO`; `GET …/evidencias/{Evidencia 2}/enlace` → `404 NO_ENCONTRADO`. Ninguno
generó `CONSULTAR_EVIDENCIA`. F-30 muestra la sección «Evidencias» con «No encontramos esta información.
Puede que no exista o que no tengas acceso» (ver O-1).

**Evidencias:** [18](../../../evidencias/B-18/18-v1-directiva-f30.png) ·
[19](../../../evidencias/B-18/19-v1-directiva-api-404.png).

### V-2 · Un expediente resuelto no admite evidencias (RF-059) — **Aprobado**

1. A · Comisión: abrir F-30 de EXP-2026-0001.
2. Desde la página, `fetch` `POST /api/v1/expedientes/{EXP-2026-0001}/evidencias` con
   `B18-informe-arbitral-valido.pdf`.

**Esperado:** F-30 no muestra **Agregar evidencia** y explica «Solo se agregan evidencias mientras el
expediente está abierto, en revisión o en recurso.»; la API responde `409 RF-059`.

**Obtenido:** como se esperaba. F-30: «Este expediente no tiene evidencias.» y la nota, sin el botón. API:
`409`, `codigo` `RF-059`, «El expediente EXP-2026-0001 está resuelto: solo se agregan evidencias mientras
está abierto, en revisión o en recurso.»

**Evidencias:** [20](../../../evidencias/B-18/20-v2-exp-0001-resuelto-409.png).

## 6. Resumen

| Criterio | Resultado |
| --- | --- |
| CA-1 Carga válida | Aprobado |
| CA-2 Rechazo por tipo | Aprobado |
| CA-3 Rechazo por tamaño | Aprobado |
| CA-4 Enlace que expira | Aprobado |
| V-1 Ámbito Liga | Aprobado |
| V-2 Expediente resuelto | Aprobado |

**Resultado global: aprobado, sin defectos.** SCRUM-467 puede pasar a Finalizado al fusionarse este PR, y
con él B-18 (SCRUM-227, Geovani).

## 7. Observaciones (sin defectos)

- **O-1 · La sección «Evidencias» se muestra con error fuera del ámbito Liga.** `PantallaDetalleExpediente`
  monta `SeccionEvidencias` para cualquiera que vea el expediente; a la Directiva (ámbito Club) el `404`
  previsto se le presenta como «No encontramos esta información…». El acceso está bien negado; solo es
  presentación. Sugerencia: ocultar la sección cuando el usuario no tiene `disciplina.expediente:CONSULTAR`
  en ámbito Liga, o mostrar «Las evidencias solo las consulta la liga». Prioridad baja.
- **O-2 · El 413 del servidor no menciona el límite.** Como `spring.servlet.multipart.max-file-size` y
  `siglim.almacenamiento.tamano-maximo` valen los dos 5 MB, Spring rechaza el archivo antes de llegar al
  servicio y el manejador global responde con el texto genérico de `ErroresTecnicos` («El archivo supera el
  tamaño permitido.»). El mensaje con el límite de `ArchivoRechazadoException.demasiadoGrande` («…tamaño
  máximo de 5 MB.») no se alcanza por HTTP. En la práctica F-30 valida antes y muestra el límite, así que
  solo afecta a clientes de la API. Prioridad baja.
- **O-3 · Datos que quedan en el compartido:** EXP-2026-0002 `ABIERTO`, origen `MANUAL`, con 2 evidencias en
  S3. Se pueden reutilizar en B-19.3 o B-22.3.
