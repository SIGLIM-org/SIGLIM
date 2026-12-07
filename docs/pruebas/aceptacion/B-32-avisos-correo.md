# Prueba de aceptación · B-32 Enviar los avisos por correo

| Campo | Valor |
| --- | --- |
| Historia | B-32 (SCRUM-241) · subtarea B-32.3 (SCRUM-492) · Sprint 4 · Could · Low · 3 SP |
| Requisitos | RF-143 (y RF-141, RF-142 de apoyo), RNF-004, RNF-012 |
| Decisiones | DEC-60 (vencimiento al arrancar), DEC-267 (Amazon SES por SMTP en *sandbox*), DEC-268 (reintentos 1-2-4-8 min), DEC-269 (plantillas y enlace absoluto), ADR-0010 |
| Pantallas | F-09 (campana de avisos), Tesorería (`/app/tesoreria`, modal «Nuevo cobro») |
| Componentes | `OyenteAvisos.avisar` → `encolar_correos_aviso` → `siglim.correos_salientes` → `EnvioCorreosService` (cada minuto, a los 30 s) → `EnvioCorreoSmtp` → SES |
| Implementó | Israel (B-32.1 #232, B-32.2 #235) |
| Versión probada | `develop` en `b6f7542` (01-dic-2026) |
| Fecha | 2026-12-01, de 16:27 a 16:45 |
| Ejecutó | Leonardo López (prueba cruzada, DEC-50), con Claude operando el navegador; Leonardo inició sesión en cada cuenta y configuró SES |
| Resultado global | **Aprobado** (4 de 4 criterios), **sin defectos** de SIGLIM. Hay 5 observaciones de configuración y despliegue (sección 5) |

B-32 envía por correo los mismos avisos de la campana (H-25). Con `SIGLIM_CORREO_HABILITADO=true`,
cada aviso que escribe `OyenteAvisos` **encola** su correo en `correos_salientes` en la **misma
transacción** que lo origina (ADR-0010 §1). Después, `EnvioCorreosService` lo **despacha** por SMTP a
Amazon SES y lo marca `ENVIADO`. Si el proveedor falla, reintenta a los 1, 2, 4 y 8 minutos, y al
quinto fallo lo deja `FALLIDO`. Ni la bitácora ni `ultimo_error` guardan el destinatario (RNF-012).

Se probó con el aviso **`COBRO_VENCIDO`** (RF-141), el único que se provoca sin esperar la hora de
un partido. Un cobro manual con fecha límite pasada vence cuando el backend arranca (DEC-60). Eso
publica `CobroVencido` y el aviso le llega a la directiva del club deudor.

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | Supabase compartido (proyecto `SIGLIM`, rama `develop` según DEC-52), con la migración `20261201090000_encolar_correos_aviso.sql` aplicada |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080`, sobre `develop` en `b6f7542`, con `siglim.tareas.vencimiento-cobros` y `siglim.tareas.envio-correos` habilitadas (valores por defecto) |
| Frontend | `npm run dev` en `http://localhost:5173` (Vite escucha en `::1`) |
| Navegador | Google Chrome con la extensión Claude in Chrome. Dos orígenes = dos sesiones a la vez: **A** `http://localhost:5173` y **B** `http://[::1]:5173` |
| Amazon SES | Región `us-east-2` (Ohio), cuenta de AWS del proyecto. Identidades verificadas: el remitente (correo institucional de Leonardo), su Gmail de pruebas y la dirección `+camilo` de ese Gmail. Credenciales SMTP del usuario IAM `siglim-smtp-leonardo`, con una política propia que solo permite `ses:SendRawEmail` |
| Buzón | Gmail de pruebas de Leonardo; las direcciones con `+` llegan al mismo buzón |

**Ajuste local (no se sube):** `backend/.env` con el bloque de correo de `.env.example`
(`SIGLIM_CORREO_HABILITADO=true`, remitente, host `email-smtp.us-east-2.amazonaws.com`, puerto 587 y
credenciales SMTP) y `SIGLIM_CORS_ORIGEN=http://localhost:5173,http://[::1]:5173`.

### Hallazgos de la preparación

- **P-1.** El 01-dic-2026, a las 16:03, la consola de SES de la cuenta del proyecto en `us-east-2`
  tenía **0 identidades**: B-32.2 se configuró en otra cuenta o región. Leonardo creó las identidades
  y las credenciales SMTP en la cuenta del proyecto, siguiendo el README del backend.
- **P-2.** El tablero de SES ofrece un asistente de *Ingress endpoint* (Mail Manager). Sirve para
  **recibir** correo y cobra por hora; no es el de las credenciales SMTP. El correcto es *SMTP settings →
  Create SMTP credentials*, que lleva a IAM.
- **P-3.** El usuario IAM que creó ese asistente quedó **sin ninguna política**: no se agregó al grupo
  `AWSSESSendingGroupDoNotRename`. Por eso falló el primer envío (CA-4). Se corrigió a las 16:38 con una
  política *inline* `siglim-ses-envio` que solo permite `ses:SendRawEmail`.
- **P-4.** El rol Administrador general no tiene acceso a Tesorería (403). Solo «Tesorero (liga)»
  tiene `tesoreria.cobro:CREAR`. Es correcto según ADR-0007; los cobros se crearon con esa cuenta.

## 2. Cuentas y datos de prueba

Las cuentas se identifican por su rol; sus correos y contraseñas no se publican.

| Cuenta | Rol y ámbito | Uso en la prueba |
| --- | --- | --- |
| **Lio tesorero** | Tesorero (liga) · LIGA | Pestaña A: crea los cobros manuales |
| **Directiva CamiloSextos** | Directiva de club · CLUB CamiloSextos (correo verificado en SES) | Pestaña B: recibe el aviso y el correo (CA-1 a CA-3) |
| **Lio Directiva Real Pascuaro** | Directiva de club · CLUB Real Patzcuaro (correo **no** verificado a propósito) | Recibe el aviso de C2 |

### Estado inicial (16:28)

| Dato | Valor |
| --- | --- |
| Cobros `PENDIENTE` con fecha límite anterior a hoy | **0**: los 19 pendientes vencen del 2 al 13 de dic, así que el arranque solo vence los cobros de esta prueba |
| `correos_salientes` | **0** filas (la tabla es nueva, de B-32.1) |

### Datos creados (16:31, pestaña A)

| Cobro | Club | Concepto | Monto | Periodo desde | Fecha límite |
| --- | --- | --- | --- | --- | --- |
| **C1** | CamiloSextos (cargo al club) | `Prueba B-32.3 correo` | 150.00 | 29/11/2026 | 30/11/2026 |
| **C2** | Real Patzcuaro (cargo al club) | `Prueba B-32.3 rechazo` | 150.00 | 29/11/2026 | 30/11/2026 |

El modal «Nuevo cobro» acepta una fecha límite pasada si no es anterior al inicio del periodo
(`CobroService.validarPeriodo`). Evidencias: `01-c1-formulario.png`, `02-c1-creado.png` (C1
`PENDIENTE`) y `03-c2-creado.png` (mensaje «Cobro «Prueba B-32.3 rechazo» registrado para Real
Patzcuaro por $150.00»).

### Bitácora del backend (reinicio de las 16:35)

```text
16:35:14.938  INFO VencimientoCobrosService : Vencimiento de cobros: 2 cobro(s) vencido(s) con fecha límite anterior a 2026-12-01 en 1453 ms
16:35:32.461  WARN EnvioCorreosService      : Envío de correos: el correo 2631c2b1-… falló en el intento 1 (MailSendException)
16:35:34.696  WARN EnvioCorreosService      : Envío de correos: el correo 78718c18-… falló en el intento 1 (MailSendException)
16:35:35.280  INFO EnvioCorreosService      : Envío de correos: 0 enviado(s), 2 por reintentar y 0 fallido(s) en 5272 ms
```

Después de corregir el permiso de IAM (P-3), los dos correos salieron solos en el **tercer intento**,
a las 16:39:32 y 16:39:34. No hubo que reiniciar nada.

## 3. Escenarios

### CA-1 · El aviso llega por correo al buzón verificado (RF-143) — **Aprobado**

**Dado** el cobro C1 `PENDIENTE` de CamiloSextos con fecha límite 30/11/2026 y el correo habilitado,
**cuando** el backend arranca y la tarea de vencimiento lo marca `VENCIDO`,
**entonces** el buzón de la Directiva CamiloSextos recibe un correo con el asunto, el texto, la acción,
el enlace absoluto y el pie esperados, sin datos personales.

| Paso | Resultado esperado | Resultado obtenido | Evidencia |
| --- | --- | --- | --- |
| 1. Crear C1 con la cuenta de Tesorero (A) | C1 `PENDIENTE` | C1 `PENDIENTE`, «Periodo desde el 29 nov 2026», 30 nov 2026 | `01-c1-formulario.png`, `02-c1-creado.png` |
| 2. Reiniciar el backend | «2 cobro(s) vencido(s)» (C1 y C2) | 16:35:14: «Vencimiento de cobros: 2 cobro(s) vencido(s)…» | Bitácora (§2) |
| 3. Despacho de `EnvioCorreosService` | «1 enviado(s)…», sin destinatario | Intentos 1 y 2 fallidos por permiso de IAM (CA-4); **enviado** en el intento 3, a las 16:39:34 | Bitácora (§2), CA-3 |
| 4. Abrir el buzón | Correo con asunto, cuerpo y enlace esperados | Llegó a las 4:39 p. m., **a Spam** (O-2). Remitente: el correo institucional «a través de amazonses.com». Asunto: «SIGLIM · Cobro vencido». Cuerpo: «Hola:», «Venció un cobro de cuota por $150.00 MXN con fecha límite del 30/11/2026.», «Consulta tus cobros en SIGLIM:», `http://localhost:5173/app/tesoreria` y el pie. Sin CURP, nombres de personas ni observaciones | `04-correo-recibido-spam.png` |

### CA-2 · El mismo aviso está en la campana y el enlace lleva al trámite (RF-142, RF-143) — **Aprobado**

| Paso | Resultado esperado | Resultado obtenido | Evidencia |
| --- | --- | --- | --- |
| 1. Directiva CamiloSextos (B), abrir la campana | Aviso «Cobro vencido» no leído, mismo texto que el correo | «2 sin leer»; el primero es «Cobro vencido · Venció un cobro de cuota por $150.00 MXN con fecha límite del 30/11/2026. · Hace 5 min · Tesorería» | `05-campana.png` |
| 2. Abrir el enlace del correo (`/app/tesoreria`) | Tesorería con C1 `VENCIDO` | C1 `VENCIDO`, con «Vencido: comunícate con Tesorería». Se abrió en el origen B (`[::1]`), que es la misma ruta con la sesión de la Directiva | `06-enlace-tesoreria.png` |

### CA-3 · La bandeja de salida registra el envío (ADR-0010 §2) — **Aprobado**

Consulta en el compartido a las 16:44 (los destinatarios se muestran por cuenta, no por correo):

| Correo | Cuenta | Estado | Intentos | Encolado | Enviado | Sin error | Asunto | Evento | Mismo texto que el aviso |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `78718c18` | Directiva CamiloSextos | `ENVIADO` | 3 | 16:35:12 | 16:39:34 | Sí | SIGLIM · Cobro vencido | `COBRO_VENCIDO` | Sí |
| `2631c2b1` | Lio Directiva Real Pascuaro | `ENVIADO` | 3 | 16:35:12 | 16:39:32 | Sí | SIGLIM · Cobro vencido | `COBRO_VENCIDO` | Sí |

Los dos correos se encolaron a las 16:35:12, **a la misma hora que su aviso**
(`notificaciones.creada_en` = 16:35:12.387), en la misma transacción del vencimiento. `intentos`
cuenta todos los intentos, incluido el que tuvo éxito.

### CA-4 · Un fallo del proveedor no bloquea el aviso ni expone el destinatario (B-32.1, RNF-004, RNF-012) — **Aprobado**

El fallo que se planeó era un destinatario sin verificar (C2). El que ocurrió fue otro, y real: SES
rechazó **los dos** envíos porque el usuario IAM no tenía permiso (P-3). La prueba es la misma: un
error del proveedor.

| Comprobación | Resultado obtenido |
| --- | --- |
| El fallo no revierte la operación | C1 y C2 quedaron `VENCIDO` y sus dos avisos existen (16:35:12), aunque el correo falló |
| Reintento con espera | Tras el intento 1: `PENDIENTE`, `intentos = 1`, `proximo_intento_en` = 16:36:30 y 16:36:32, un minuto después (DEC-268). Intento 2, también fallido; intento 3, enviado |
| `ultimo_error` sin destinatario | `MailSendException: … 554 Access denied: User 'arn:aws:iam::…:user/siglim-smtp-leonardo' is not authorized to perform 'ses:SendRawEmail' on resource 'arn:aws:ses:us-east-2:…:identity/<correo>'`. **La dirección quedó reemplazada por `<correo>`** |
| Bitácora sin destinatario | «el correo 2631c2b1-… falló en el intento 1 (MailSendException)»: solo el id y el tipo de excepción |
| Recuperación sin intervención | Al corregir el permiso, el siguiente reintento envió los dos correos; `ultimo_error` volvió a quedar vacío |

## 4. Resultados

| Criterio | Resultado | Observaciones |
| --- | --- | --- |
| CA-1 Correo recibido | **Aprobado** | Llega a Spam (O-2) |
| CA-2 Aviso en la campana y enlace | **Aprobado** | — |
| CA-3 Registro `ENVIADO` | **Aprobado** | `intentos` incluye el envío exitoso |
| CA-4 Fallo sin bloqueo ni datos personales | **Aprobado** | Fallo real de IAM en lugar del destinatario sin verificar |

## 5. Observaciones (sin defectos de SIGLIM)

| Id | Observación | Sugerencia |
| --- | --- | --- |
| O-1 | B-32.2 no dejó SES configurado en la cuenta del proyecto (P-1), y el asistente de la consola creó el usuario SMTP sin permisos (P-3) | Agregar al README del backend: «después de *Create SMTP credentials*, comprueba en IAM → Users → *Permissions* que el usuario tenga `ses:SendRawEmail`» |
| O-2 | Los correos llegan a **Spam** con el aviso «no está autenticado», porque el remitente es una dirección `@morelia.tecnm.mx` sin dominio verificado (DMARC) | Ya está contemplado en PEN-037 (dominio propio con DKIM) para producción. Para la demo, marcar «Parece seguro» o usar un Gmail como remitente |
| O-3 | SES **entregó** a `+directiva`, aunque esa dirección no estaba verificada | Revisar en *SES → Account dashboard* si la cuenta está en *sandbox*. Si no lo está, cualquier destinatario recibe correos: cuidar los datos de prueba |
| O-4 | `ultimo_error` guarda el **ARN de IAM con el número de cuenta de AWS**. No es un dato personal, pero sí un identificador de la infraestructura. Además, al enviarse con éxito se borra el último error y el historial solo queda en la bitácora | Menor; se puede dejar así. Si se quiere, enmascarar `arn:aws:…` igual que el correo |
| O-5 | El enlace del correo usa `SIGLIM_FRONTEND_ORIGEN` (`http://localhost:5173` en local) | Al desplegar, apuntar esa variable al dominio público |

## 6. Limpieza

Los cobros C1 y C2 quedan `VENCIDO` como datos de prueba, con «Prueba B-32.3» en el concepto. Las
identidades de SES y las credenciales SMTP se conservan para la demostración (T-05). Después de la
prueba se puede volver a `SIGLIM_CORREO_HABILITADO=false` en el `.env` local, para no mandar correos
reales mientras se prueban otras historias.
