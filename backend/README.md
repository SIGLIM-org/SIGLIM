# SIGLIM · Backend

API REST de SIGLIM: Spring Boot 4.1, Java 21, Spring JDBC y PostgreSQL en Supabase.
Reglas para agentes de IA: [`AGENTS.md`](AGENTS.md) · Contrato REST:
[`convenciones-api.md`](../docs/arquitectura/convenciones-api.md).

## Requisitos

- JDK 21 (`java -version`). Maven **no** es necesario: el proyecto trae Maven Wrapper (`mvnw`).
- Un proyecto de Supabase con el esquema de `supabase/migrations/` aplicado y **JWT Signing Keys**
  asimétricas activadas (Authentication → JWT Keys).

## Configuración

```bash
cp .env.example .env    # Windows: copy .env.example .env
```

| Variable | Descripción |
| --- | --- |
| `DB_URL` | Cadena JDBC de Supabase (Connect → JDBC → *Transaction pooler*, puerto 6543) terminada en `?currentSchema=siglim&prepareThreshold=0` (ADR-0014) |
| `DB_USERNAME` / `DB_PASSWORD` | Usuario del pooler (`postgres.<ref>`) y contraseña de la base de datos |
| `SUPABASE_URL` | `https://<ref>.supabase.co`, sin diagonal final; de aquí se derivan el JWKS y el emisor del JWT |
| `SUPABASE_SECRET_KEY` | Clave secreta del proyecto para invitar cuentas desde el backend (H-03.1, ADR-0003). Es `sb_secret_…` o el JWT de `service_role`; **nunca** va al frontend |
| `SIGLIM_CORS_ORIGEN` | Orígenes del frontend permitidos, separados por coma (convenciones de API §5) |
| `SIGLIM_FRONTEND_ORIGEN` | Un solo origen del frontend, sin ruta ni diagonal final, al que vuelve el enlace de la invitación (DEF-03). El backend le agrega `/restablecer-contrasena`; esa URL completa debe estar en Supabase → Authentication → URL Configuration → *Redirect URLs*, o Supabase manda a la *Site URL* sin avisar |
| `SIGLIM_LIGA_ID` | UUID de la liga activa (ADR-0011 §5); en `.env.example` está el de la semilla |

El detalle y los valores de ejemplo están en [`.env.example`](.env.example). Si falta una variable o
tiene un formato incorrecto, la aplicación no arranca y el error dice cuál es. Una prueba
(`VariablesEntornoDocumentadasTest`) falla si `application.yml` usa una variable que no esté en
`.env.example`: al agregar una, documéntala ahí en el mismo PR.

## Autenticación

La API valida el `access_token` de Supabase Auth (`Authorization: Bearer <token>`) con las llaves
públicas del proyecto (`<SUPABASE_URL>/auth/v1/.well-known/jwks.json`, ES256), sin llamar a
Supabase en cada petición (ADR-0003). Solo son públicas `GET /api/v1/salud`,
`GET /api/v1/publico/**` y `GET /actuator/health`; todo lo demás responde
`401` con `codigo: "NO_AUTENTICADO"` si no hay token o si está vencido o no es válido.

Para probar a mano con un token real, inicia sesión con la API de Supabase Auth y copia el
`access_token` (vive 1 hora). **No lo pegues en chats ni lo guardes en el repositorio.**

## Almacenamiento de documentos (AWS S3)

Los documentos e imágenes (INE, fotos, comprobantes, evidencias) se guardan en un bucket privado de
S3 y se leen solo con URL prefirmadas de 60 s ([ADR-0013](../docs/arquitectura/adr/0013-documentos-en-aws-s3.md)).
El componente es `compartido.almacenamiento.AlmacenamientoDocumentos`: valida el tipo por firma
binaria (JPEG, PNG, WebP, PDF) y el tamaño (5 MB), sube con SHA-256 y genera la URL prefirmada. No
autoriza, no audita ni escribe en la base de datos: eso lo hace el servicio que lo usa.

| Variable | Descripción |
| --- | --- |
| `SIGLIM_S3_BUCKET` | Bucket privado, por ejemplo `siglim-documentos-dev-<sufijo>` |
| `AWS_REGION` | `us-east-2` (la región que la cuenta por proyectos asigna a México) |
| `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` | Llaves de **tu** usuario IAM (secretas y personales); pueden quedar vacías |

**Credenciales.** Si las dos llaves están en `backend/.env`, el backend las usa. Si las dejas vacías,
el SDK usa su cadena predeterminada: el perfil de `~/.aws/credentials` o las variables reales del
sistema. Las llaves de `.env` se leen desde la configuración de Spring y no las ve el SDK por su
cuenta, porque `.env` no se carga como variables del sistema operativo. Poner solo una de las dos
impide que la aplicación arranque.

**Pruebas.** `AlmacenamientoDocumentosS3IT` corre en cada `verify` contra S3Mock en un contenedor
(requiere Docker). La prueba contra el bucket real, que comprueba que la URL prefirmada vence y que
el bucket no es público, está desactivada por defecto. Para correrla con las llaves de tu `.env`:

```bash
./mvnw verify -Dit.test=AlmacenamientoDocumentosAwsIT -Dsiglim.s3.pruebaReal=true
```
En PowerShell, encierra cada `-D` entre comillas:
`./mvnw verify "-Dit.test=AlmacenamientoDocumentosAwsIT" "-Dsiglim.s3.pruebaReal=true"`

Sube un PDF pequeño a `liga/00000000-0000-0000-0000-000000000000/evidencias/…`; el objeto queda
en el bucket porque el usuario IAM no tiene permiso de borrado.

### Nota de costos (T-04.3)

Precios de lista de S3 Standard en `us-east-2` (verifícalos en la
[calculadora de AWS](https://calculator.aws/) antes de presentarlos):

| Concepto | Precio aproximado |
| --- | --- |
| Almacenamiento | US$0.023 por GB-mes |
| Cargas (`PUT`) | US$0.005 por cada 1,000 |
| Lecturas (`GET`) | US$0.0004 por cada 1,000 |

- **Temporada real:** con la estimación de ADR-0008 (15,000 personas × 3 documentos de ~300 KB ≈
  13 GB) el almacenamiento cuesta unos **US$0.30 al mes**; cargar los ~45,000 documentos, unos
  US$0.23 una sola vez. Las lecturas con URL prefirmada son centavos al mes. El versionado suma lo
  que ocupen las versiones anteriores, que solo existen si un archivo se sobrescribe.
- **Demo:** unos cuantos MB y decenas de peticiones: el costo es prácticamente cero.
- **Límite de gasto:** La cuenta de AWS del equipo usa el **plan gratuito** (consultado el 26-oct-2026): no genera cargos, incluye US$120 en créditos y vence el **26 de abril de 2027**. Al vencer o agotarse los créditos, AWS suspende la cuenta (y después la cierra con sus recursos, incluido el bucket) si no se actualiza al plan de pago. Para operar después de esa fecha, la Liga debe actualizar el plan o usar una cuenta propia (ver «Consecuencias» en ADR-0013).

## Avisos por correo (Amazon SES)

Los avisos de la campana (cédula pendiente, con plazo vencido o devuelta; cobro vencido; programación
publicada) también llegan por correo ([ADR-0010](../docs/arquitectura/adr/0010-notificaciones-y-correo.md),
DEC-267 a DEC-269). Cada aviso encola su correo en `correos_salientes` en la misma transacción y la tarea
`EnvioCorreosService` lo envía cada minuto por SMTP a **Amazon SES en modo *sandbox*** (`us-east-2`, la
cuenta de AWS del proyecto). El texto sale de `notificaciones.PlantillaCorreo`: texto plano en español con
el aviso, la acción que toca y el enlace al trámite, sin datos personales. Supabase Auth (invitaciones y
contraseñas) sigue con Brevo (DEC-68).

| Variable | Descripción |
| --- | --- |
| `SIGLIM_CORREO_HABILITADO` | `false` por defecto: no se encola ni se envía nada. Con `true`, las demás son obligatorias |
| `SIGLIM_CORREO_REMITENTE` | Correo verificado en SES desde el que salen los avisos |
| `SIGLIM_SMTP_HOST` / `SIGLIM_SMTP_PUERTO` | `email-smtp.us-east-2.amazonaws.com` y `587` (STARTTLS) |
| `SIGLIM_SMTP_USUARIO` / `SIGLIM_SMTP_CONTRASENA` | Credenciales **SMTP** de SES (secretas). No son las llaves de IAM de S3 |

**Configuración en AWS** (la hace quien administra la cuenta, en la consola de SES con la región
`us-east-2` seleccionada):

1. *Verified identities → Create identity → Email address* con el correo remitente; confirmar el enlace
   que llega a ese buzón. Sin dominio propio (PEN-037) no hay DKIM ni DMARC y algunos correos pueden
   llegar a spam.
2. En *sandbox* SES solo entrega a correos verificados: crear una identidad por cada correo del equipo y
   de las cuentas de prueba; cada persona confirma el enlace en su buzón.
3. *SMTP settings → Create SMTP credentials*: AWS muestra el usuario y la contraseña **una sola vez**.
   Se comparten por un canal privado (nunca en Jira, GitHub ni chats de grupo) y cada quien los pone en
   su propio `backend/.env`.
4. No pedir la salida del *sandbox* mientras sea demostración. Límites: 200 correos al día y 1 por
   segundo; la tarea despacha hasta 20 por minuto.

**Probarlo.** Con las variables en `.env` y `SIGLIM_CORREO_HABILITADO=true`, cualquier evento que avise a
una cuenta con correo verificado (por ejemplo, enviar una cédula a validación) deja el correo en
`correos_salientes` y la tarea lo envía en menos de un minuto. El estado (`PENDIENTE`, `ENVIADO` o
`FALLIDO`), los intentos y el último error, sin destinatarios, quedan en esa tabla. Las pruebas
automáticas no usan SES: `EnvioCorreosServiceTest`, `PlantillaCorreoTest` y `NotificacionesIT` usan un
doble del proveedor.

### Nota de costos de SES (B-32.2)

Precios de lista de Amazon SES (verifícalos en la [página de precios](https://aws.amazon.com/ses/pricing/)
o en la [calculadora de AWS](https://calculator.aws/) antes de presentarlos):

| Concepto | Precio aproximado |
| --- | --- |
| Correos enviados | US$0.10 por cada 1,000 |
| Datos de los correos | US$0.12 por GB; los avisos son de texto plano de ~1 KB, así que no cuenta |

- **Demo (*sandbox*):** unos cuantos correos al día, como máximo 200: menos de un centavo al mes.
- **Temporada real:** la publicación de una jornada avisa a la directiva de cada club que juega; con
  ~200 clubes, varias categorías y los avisos de cédulas y cobros, del orden de 5,000 a 10,000 correos al
  mes cuestan **US$0.50 a US$1.00 al mes**. Requiere pedir a AWS la salida del *sandbox* y, para no caer
  en spam, un dominio propio verificado con DKIM (PEN-037).
- **Límite de gasto:** el envío se descuenta de los créditos del plan gratuito de la cuenta (ver la nota
  de costos de S3) y deja de funcionar si la cuenta se suspende.

## Ejecutar

```bash
./mvnw spring-boot:run      # Windows: mvnw.cmd spring-boot:run
```

- Salud: <http://localhost:8080/actuator/health>
- API en ejecución: <http://localhost:8080/api/v1/salud> → `{"estado":"OK"}`

## Probar

```bash
./mvnw verify
```

`verify` corre las pruebas unitarias y de controlador (surefire) y después las de integración `*IT`
(failsafe), que levantan PostgreSQL 17 en un contenedor con el esquema de `supabase/migrations/`.
Estas requieren **Docker Desktop encendido**; sin Docker se omiten y el resumen de failsafe muestra
`Skipped`.

## Abrir en el IDE

IntelliJ IDEA: *File → Open* → selecciona `backend/pom.xml` → *Open as Project*.
VS Code: extensión *Extension Pack for Java* y abre la carpeta `backend/`.

## Nota para Windows y Git

Si `./mvnw` no es ejecutable después de clonar en Linux/macOS, ejecuta una vez desde la raíz del
repositorio: `git update-index --chmod=+x backend/mvnw` y haz commit.
