# Base de datos (Supabase / PostgreSQL)

Esquema versionado del sistema. Documentación de cada tabla:
[`docs/base-de-datos/diccionario-de-datos.md`](../docs/base-de-datos/diccionario-de-datos.md).
Reglas del flujo: [ADR-0004](../docs/arquitectura/adr/0004-migraciones-supabase.md). Esquema propio y
roles: [ADR-0014](../docs/arquitectura/adr/0014-esquema-propio-y-roles-de-base-de-datos.md).

## Contenido

| Archivo | Qué contiene |
| --- | --- |
| `migrations/20261020090000_esquema_inicial.sql` | Migración inicial de la Rev. 0.4.1 (DEC-42): esquema `siglim`, roles `siglim_app` y `siglim_publico`, enums, 72 tablas, índices, triggers de reglas e historial, `calcular_tabla`, vistas `v_publica_*`, RLS por ámbito, comentarios de columnas y semilla (liga, perfil Sistema, 13 roles, permisos del Apéndice E, catálogos `[DEMO]`). Se ejecuta en una sola transacción. |
| `migrations/20261022143000_fijar_search_path_error_negocio.sql` | Fija el `search_path` de `error_negocio` (aviso 0011 del asesor de seguridad de Supabase). Sin cambio de comportamiento. |
| `migrations/20261027140000_proteger_inmutables_truncate.sql` | Impide vaciar `auditoria`, `resoluciones` y `parametros_temporada` con `TRUNCATE`, directo o por cascada (SCRUM-397, RNF-015). |
| `verificar_migraciones.sh` | Comprueba, sin modificar nada, que el proyecto compartido tenga registradas todas las versiones de `migrations/` (solo lectura; requiere `psql`). |
| `seed.sql` | Semilla de demostración con datos ficticios (T-05.1). No es una migración: se carga a mano. Ver [Semilla de demostración](#semilla-de-demostración). |
| `pruebas/` | Pruebas SQL de los flujos (P-01 a P-11) y de los desempates, con un simulador mínimo de Supabase para PostgreSQL local. Ver [`pruebas/README.md`](pruebas/README.md). |

La migración de la Rev. 0.3 quedó en
[`docs/base-de-datos/historico/`](../docs/base-de-datos/historico/) y no se aplica.

## Proyecto compartido del equipo: las migraciones se aplican al fusionar

El proyecto **SIGLIM** de Supabase debe estar conectado al repositorio con la integración de GitHub
de Supabase, con **`develop` como rama de producción**
([DEC-52](../docs/requisitos/decisiones/registro-de-decisiones.md)). Al fusionar un PR en `develop`,
la verificación **«Supabase Preview»** compara `supabase/migrations/` con el historial del proyecto
(`supabase_migrations.schema_migrations`) y aplica solo las migraciones que no estén registradas.
El PR de cierre de sprint (`develop → main`) ya no aplica nada: esas migraciones ya están.

> 🗄️ **Lo que se fusiona en `develop` llega de inmediato a la base que usa todo el equipo.** Antes
> de fusionar un PR con migración, deben pasar `pruebas/ejecutar.sh` y `./mvnw verify` (backend).
> Después del merge, confirma que se aplicó: *Database → Migrations* en el panel de Supabase,
> `supabase migration list` con la CLI vinculada o `verificar_migraciones.sh` (solo lectura). Si la
> verificación «Supabase Preview» falla, no se aplicó nada (la migración va en una transacción):
> corrige con **otra** migración en un PR nuevo.

**Configuración esperada de la integración** (revísala y reconéctala si el proyecto dejó de aplicar
merges; ver el aviso siguiente):
*Project Settings → Integrations → GitHub Integration*: repositorio `SIGLIM-org/SIGLIM`, *Working
directory* `.`, **Production branch `develop`** y **Deploy to production** activado.

> ⚠️ La integración se configuró originalmente con `israelweil/SIGLIM`. Al transferirse el
> repositorio a `SIGLIM-org` (5 de noviembre de 2026), la instalación dejó de recibir los merges y
> las migraciones posteriores no se aplicaron (DEF-07). Si el repositorio cambia de nombre o de
> propietario, actualiza la integración **antes** del siguiente merge. El procedimiento y la
> comprobación están en [`CONTRIBUTING.md` §1](../CONTRIBUTING.md#si-una-migración-no-aparece-en-el-proyecto-compartido).

- **No apliques migraciones a mano** (SQL Editor) en el proyecto compartido: el SQL Editor no
  registra la migración en el historial y la integración intentará aplicarla otra vez al siguiente
  merge en `develop`.
- Si ya se aplicó una a mano, regístrala como aplicada (equivale a
  `supabase migration repair --status applied <versión>`):
  ```sql
  INSERT INTO supabase_migrations.schema_migrations (version, name)
  VALUES ('AAAAMMDDHHMMSS', 'descripcion') ON CONFLICT (version) DO NOTHING;
  ```
- Antecedente: la migración inicial se aplicó con el SQL Editor y el historial quedó vacío; al
  fusionar el PR #10, la integración intentó repetirla y falló con `schema "siglim" already exists`
  (sin aplicar nada, porque va en una transacción). Se corrigió registrando `20261020090000` y
  `20261022143000` el 22 de octubre de 2026.

## Aplicar el esquema en un proyecto nuevo (personal o de pruebas)

**Opción A — SQL Editor (sin instalar nada):** no registra el historial; úsala solo en proyectos
que no estén vinculados a GitHub.
1. Abre tu proyecto en Supabase → *SQL Editor* → *New query*.
2. Pega el contenido completo de `migrations/20261020090000_esquema_inicial.sql` y pulsa *Run*.
   Si algo falla, nada queda aplicado (todo va en una transacción).
3. En *Authentication → Users* invita o crea al usuario administrador con su correo.
4. En el *SQL Editor* ejecuta:
   ```sql
   SELECT siglim.registrar_administrador_inicial('correo@ejemplo.com');
   ```
   Crea su perfil y le asigna el rol `ADMINISTRADOR_GENERAL` con ámbito de liga.

El esquema `siglim` **no** se agrega a *Settings → API → Exposed schemas*: los datos solo se leen a
través del backend (AGENTS.md §9).

**Opción B — Supabase CLI:**
```bash
supabase login
supabase link --project-ref <ref-del-proyecto>
supabase db push          # aplica las migraciones pendientes al proyecto remoto
```

## Semilla de demostración

[`seed.sql`](seed.sql) carga datos **ficticios** para el recorrido completo de T-05 (temporada → club →
registro validado → jornada aprobada → designación → partido → cédula validada → tabla → portal) y para
la demostración de la liguilla (B-25). No es una migración: la integración de GitHub **no** la ejecuta
en `develop`, y nunca se copia a `migrations/`.

**Qué carga.** Todo lleva el sufijo «(demo)» y UUID fijos con el prefijo `5eedTTTT-0000-4000-8000-…`
(`TTTT` = tipo de dato; la lista está al inicio del archivo). Reutiliza la liga, los roles, los tipos de
documento y el aviso de privacidad v1 de las migraciones.

| Dato | Contenido |
| --- | --- |
| Temporada | «Temporada Demo 2027» `ACTIVA` (5-sep-2026 a 27-jun-2027), una vuelta. Parámetros `[DEMO]` (`es_demo`): 8 clasificados, liguilla a partido único y empate por penales |
| Organización | 8 clubes con afiliación aprobada; 16 equipos; 12 jugadores adultos por equipo (192) con registro `ACTIVO`, sus 3 documentos `APROBADO` y consentimiento. CURP sintéticas `DEMO…MNDMO…`; correos solo `@example.com` |
| Canchas y árbitros | Sede y 4 canchas de la unidad deportiva con disponibilidad sáb/dom 08:00-18:00 toda la temporada; 6 árbitros `VALIDADO` (uno por cada club 1 a 6) con perfil `ARBITRO` y la misma disponibilidad |
| Libre (domingo) | 1 grupo de 10 equipos con la fase regular completa: 9 jornadas `PUBLICADO` (6-sep a 1-nov-2026), 45 partidos `FINALIZADO` con designación, cédula aprobada por el árbitro central, goles y resultado oficial. Tabla sin empates en puntos: 25, 21, 19, 18, 16, 15, 9, 5, 4 y 0; el corte 8.º/9.º (5 y 4 pts) está libre |
| Femenil (sábado) | 1 grupo de 6 equipos con el calendario generado (15 emparejamientos de las fechas 1 a 5) y las fechas de programación 1 a 5 (semanales, del 5-dic-2026 al 3-ene-2027), sin jornadas ni partidos. La fecha 1 (5 y 6 de diciembre) ya pasó el día de la demo: al asignarla y publicarla, sus partidos pasan solos a `EN_CURSO` (RF-127) y su cédula se puede capturar; el backend no abre la cédula de un partido que todavía no empieza |

Cada estado se alcanza con las transiciones que aceptan los triggers (no se desactiva ninguno), con el
usuario y el motivo de cada paso, como lo hace el backend. Libre se programó a mano (jornadas sin fecha):
por eso las fechas de programación 1 a 5 solo tienen el calendario de Femenil y su asignación automática
(`POST /fechas/{id}/asignacion`) no choca con jornadas ya publicadas (RF-090). **No regeneres el
calendario de Libre**: crearía emparejamientos para un grupo que ya jugó su fase regular.

No carga la foto de la tabla por jornada (`tabla_historial`, B-16), los cobros automáticos por partido
(B-30) ni la auditoría de cada operación: los escribe el backend. Los documentos son solo filas: sus
archivos no existen en S3 y su vista previa no abre.

**Cuentas que invitar antes** (*Authentication → Users → Invite user*), con su rol:

| Correo | Rol en la demo |
| --- | --- |
| `lopezmezaleonardo553+programador@gmail.com` | `PROGRAMADOR` (liga) |
| `lopezmezaleonardo553+presidente@gmail.com` | `PRESIDENTE` (liga) |
| `lopezmezaleonardo553+capturista@gmail.com` | `CAPTURISTA` (liga) |
| `lopezmezaleonardo553+comision@gmail.com` | `COMISION_ARBITRAJE` (liga) |
| `lopezmezaleonardo553+camilo@gmail.com` | `DIRECTIVA_CLUB` de «Club Halcones del Valle (demo)» |
| `lopezmezaleonardo553+directiva@gmail.com` | `DIRECTIVA_CLUB` de «Deportivo Los Fresnos (demo)» |

Si ya hay un perfil con ese correo (sin importar mayúsculas), la semilla lo reutiliza y solo le agrega
el rol; si no, lo crea. Al final enlaza cada perfil con su cuenta de Auth (`lower(email)` = correo); si
la cuenta todavía no existe, lo avisa y sigue. Los perfiles de la Secretaría y de los árbitros no tienen
cuenta: los usa la semilla para validar registros y aprobar cédulas.

**Orden.** Siempre **después de todas las migraciones** de `migrations/`, como dueño del esquema.

**Cómo cargarla en el proyecto compartido:**

1. Confirma que el proyecto tiene todas las migraciones (`verificar_migraciones.sh` o *Database →
   Migrations*).
2. Si la liga tiene otra temporada `ACTIVA` (por ejemplo «Temporada 2026–2027»), ciérrala **desde la
   aplicación**. Solo puede haber una activa (RN-058): la semilla se detiene sin cargar nada si la
   encuentra. Tampoco carga si uno de sus nombres o CURP ya lo usa otro registro, ni si la temporada de
   la semilla ya está cerrada.
3. Invita las cuentas de la tabla anterior.
4. *SQL Editor → New query* → pega el contenido completo de `seed.sql` → *Run*. Va en una sola
   transacción: si algo falla, no queda nada. El editor muestra la tabla de Libre; los avisos de
   verificación (conteos, cuentas, tabla y corte 8.º/9.º) salen en la consola de `psql`
   (`psql "$URL_DE_CONEXION" -f supabase/seed.sql`).
5. Si invitaste una cuenta después, vuelve a ejecutarla: es idempotente (no duplica ni cambia lo que ya
   cargó) y solo enlaza las cuentas nuevas.

La semilla no borra ni modifica datos que no sean suyos. Para probarla en local:
`pruebas/probar_semilla.sh` (ver [`pruebas/README.md`](pruebas/README.md)).

## Reglas

- **Nunca edites una migración ya aplicada.** Crea una nueva:
  `supabase migration new descripcion_corta` o a mano con el formato `AAAAMMDDHHMMSS_descripcion.sql`.
- No cambies tablas desde el panel web de Supabase sin escribir la migración equivalente.
- Toda migración nueva actualiza el diccionario de datos en el mismo PR y conserva verdes las
  pruebas de `pruebas/`.
- Los datos de prueba (clubes, equipos ficticios) van en `seed.sql`, nunca en una migración.
