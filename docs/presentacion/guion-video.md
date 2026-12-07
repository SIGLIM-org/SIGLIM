# Guion del video — SIGLIM, sistema completo (10 min)

| Campo | Valor |
| --- | --- |
| Tarea | T-05.4 (SCRUM-325) · Historia T-05 (SCRUM-197) |
| Entrega | Lunes 7 dic 2026 (extra de la presentación del miércoles 9 dic, 10:30, Liga 3 – Leo) |
| Versión del sistema | `develop` `e2ad8ba` (incluye DEF-15/16/17 y T-05.3) |
| Equipo | López Meza Leonardo (L) · Olvera Bucio Jose Israel (I) · Olvera Lobato David Geovani (G) |
| Entorno | **LOCAL** (Supabase CLI + backend + frontend en la máquina de Leonardo). **Nunca** el compartido: ahí la fecha 1 de Femenil se reserva para la demo en vivo. |

> Regla: si una escena requiere tocar el proyecto compartido de Supabase (`vxnbkurpqmjwrctwrrln`), **no se graba**.
> Comprobar antes de cada toma que el `.env` del backend y del frontend apuntan a `127.0.0.1:54321`.

---

## 0. Preparar el entorno local (no se graba, ~30 min la primera vez)

Requisitos: Docker Desktop encendido, Supabase CLI (`npx supabase --version`), JDK 21, Node 22.

```bash
# 0.1 Copia de trabajo aparte para no dejar config.toml en el repo
git clone <ruta-local-de-SIGLIM> ../siglim-video && cd ../siglim-video && git checkout develop
npx supabase init            # crea supabase/config.toml (NO se sube)
npx supabase start           # imprime API URL, DB URL, anon/publishable y service_role/secret keys
```

| Paso | Qué hacer | Comprobación |
| --- | --- | --- |
| 0.2 | `npx supabase db reset` (aplica `supabase/migrations/` en orden; sin semilla todavía) | Termina sin errores |
| 0.3 | Studio local (`http://127.0.0.1:54323`) → Authentication → *Add user* (con contraseña, *Auto confirm*) para: admin (correo institucional), `+programador`, `+presidente`, `+capturista`, `+comision`, `+camilo`, `+directiva`, `+arbitro` (todos `lopezmezaleonardo553+…@gmail.com`) | 8 usuarios |
| 0.4 | `select siglim.registrar_administrador_inicial('<correo-institucional>');` en el SQL Editor local | Devuelve el perfil |
| 0.5 | `psql "postgresql://postgres:postgres@127.0.0.1:54322/postgres" -f supabase/seed.sql` | Avisos de verificación: conteos, tabla de Libre, corte 8.º/9.º libre |
| 0.6 | Repetir en local la designación del «Árbitro de prueba» (+arbitro) como central de **Ciervos Azules vs Colibríes de Oro** de la fecha 1 (mismo SQL que se usó en T-05.2 sobre el compartido; ver `docs/pruebas/aceptacion/T-05-recorrido-completo.md`) | El árbitro aparece en la designación |
| 0.7 | `backend/.env` local: `DB_URL=jdbc:postgresql://127.0.0.1:54322/postgres`, `DB_USERNAME/PASSWORD=postgres`, `SUPABASE_URL=http://127.0.0.1:54321`, `SUPABASE_SECRET_KEY=<secret local>`, `SIGLIM_CORREO_HABILITADO=false`. `frontend/.env.local`: `VITE_SUPABASE_URL=http://127.0.0.1:54321`, `VITE_SUPABASE_PUBLISHABLE_KEY=<publishable local>`, `VITE_API_URL=http://localhost:8080` | `GET /actuator/health` → `UP` |
| 0.8 | `./mvnw spring-boot:run` y `npm run dev` | `http://localhost:5173` abre el portal con «Temporada Demo 2027» |
| 0.9 | **Ensayo de la demo** (sirve también para T-05.4 §2): en local, programar la fecha 1, volver a asignar sobre el borrador, enviar, aprobar, esperar EN_CURSO, cédula, liguilla (con +programador), reporte. Anotar cualquier fallo. | Recorrido completo sin errores |

> Si `supabase start` no levanta (Docker, puertos), plan alterno: se graba solo lo que **no** modifica la fecha 1
> en el compartido (portal, administración, organización, la vista previa de la liguilla **sin Generar**, reportes)
> y la parte de cédula se toma de las evidencias de T-05.2 (`docs/pruebas/aceptacion/evidencias/T-05/P1–P8.png`)
> con narración encima. Decidirlo antes de las 18:00 del 7 dic.

**Grabación:** OBS o Xbox Game Bar a 1920×1080, 30 fps; navegador al 100 % de zoom; una ventana de Chrome por cuenta
(perfiles separados o ventanas de incógnito distintas) para no cerrar sesión entre escenas; notificaciones del
sistema desactivadas; micrófono con prueba de 10 s. Se graba por escenas y se une al final (Clipchamp o
DaVinci Resolve); cada escena admite repetir toma.

---

## 1. Escenas

Tiempo total objetivo: **10:00** (margen ±20 s). «Voz» indica quién narra.

| # | Tiempo | Voz | Cuenta / ventana | Ruta | Qué se ve |
| --- | --- | --- | --- | --- | --- |
| 1 | 0:00–0:40 | G | — (portal público) | `/` | Portada, menú del portal |
| 2 | 0:40–1:30 | G | — | `/calendario` → `/resultados` → `/tabla` → `/equipos` → `/comunicados` | Portal sin sesión |
| 3 | 1:30–2:30 | I | Admin | `/app/administracion/temporadas` → `…/:temporadaId/estructura` → `/app/administracion/roles` → `/app/administracion/usuarios` | Temporada, categorías y grupos, roles y permisos |
| 4 | 2:30–3:20 | G | Directiva (+camilo) | `/app/organizacion/clubes` → `/app/organizacion/jugadores` → `…/jugadores/:registroId/documentos` | Club, plantel, registro y documentos |
| 5 | 3:20–4:50 | L | Programador | `/app/programacion/jornadas` → asignar la fecha 1 de Femenil → `/app/programacion/jornadas/fechas/:fechaId/revision` → enviar | Programación automática |
| 6 | 4:50–5:30 | L | Presidente | `/app/programacion/jornadas/fechas/:fechaId/revision` → aprobar · después `/app/partidos/:partidoId` | Aprobación; partido en EN_CURSO |
| 7 | 5:30–6:50 | I | Capturista → Árbitro (+arbitro) | `/app/cedulas` → `/app/partidos/:partidoId/cedula` · `/app/mis-designaciones` → `/app/partidos/:partidoId/validacion` | Cédula de Ciervos vs Colibríes y validación |
| 8 | 6:50–7:30 | I | — (portal) | `/resultados` → `/tabla` | Resultado oficial y tabla de Femenil |
| 9 | 7:30–8:20 | G | Programador (+programador; `competencias.fase:EDITAR`) | `/app/partidos/tabla` → `/app/partidos/liguilla` | Corte 8.º/9.º y cruces de Libre |
| 10 | 8:20–9:00 | I | Comisión (+comision) | `/app/programacion/designaciones` → `/app/disciplina/castigados` | Designaciones y disciplina |
| 11 | 9:00–9:35 | L | Admin | `/app/administracion/reportes` → exportar PDF y Excel → `/app/administracion/auditoria` | Reporte descargado y bitácora |
| 12 | 9:35–10:00 | L | — | `/` | Cierre |

---

## 2. Narración por escena

Texto para leer en voz alta (≈ 140 palabras por minuto). Se puede ajustar la redacción, no los datos.

**Escena 1 — Presentación (G, 0:40)**
«Somos López Meza Leonardo, Olvera Bucio Jose Israel y Olvera Lobato David Geovani, de Ingeniería en Software
del Tecnológico de Morelia. Les presentamos SIGLIM, el Sistema de Gestión de la Liga Municipal de Futbol Amateur
de Morelia. La liga hoy se administra en papel y hojas de cálculo: registros, calendario, cédulas y sanciones.
SIGLIM concentra todo ese trabajo en una aplicación web, con roles para cada persona de la liga y un portal
público para aficionados y equipos.»

**Escena 2 — Portal público (G, 0:50)**
«Cualquiera puede entrar al portal sin cuenta. Aquí está el calendario de la temporada vigente, los resultados
oficiales, la tabla de posiciones por categoría y grupo, los equipos y los comunicados de la liga. Todo lo que
se ve aquí sale de los mismos datos que capturan los roles internos: no hay que pasarlo a mano a otro lado.»

**Escena 3 — Administración (I, 1:00)**
«Entramos como Administrador. La temporada Demo 2027 tiene sus categorías y grupos; los parámetros de cada
categoría, como el número de clasificados a la liguilla y el desempate por penales, se definen aquí. SIGLIM tiene
doce roles; sus permisos los puede ajustar el Administrador desde esta pantalla, sin tocar código. Cada cuenta
se identifica por correo y cada persona por su CURP.»

**Escena 4 — Directiva de club (G, 0:50)**
«Ahora como Directiva de un club. La directiva da de alta a sus jugadores, sube sus documentos y el sistema
valida que el registro esté completo y que el jugador no esté en otro equipo de la misma categoría. Solo los
registros activos pueden alinearse en una cédula.»

**Escena 5 — Programación automática (L, 1:30)**
«Esta es la parte central del sistema. El Programador abre la fecha 1 de Femenil y pide la asignación
automática. SIGLIM toma los emparejamientos de la temporada y asigna a cada partido cancha, horario y árbitro
central, respetando la disponibilidad de las canchas y de los árbitros, el horario de sábado y la localía.
[Clic en asignar.] En segundos queda la propuesta: local contra visitante, cancha, hora y árbitro, agrupada por
categoría y grupo, como la pidió la liga. El Programador puede cambiar lo que quiera antes de enviarla.
[Enviar.] La fecha va a revisión de la Presidencia.»

**Escena 6 — Aprobación (L, 0:40)**
«La Presidencia revisa la fecha completa y la aprueba. Al aprobarse, se publica en el portal. Una tarea
automática del servidor revisa cada minuto qué partidos ya llegaron a su hora y los pone en curso; solo
entonces se puede abrir la cédula.» *(Cortar la espera de ~1 min en edición.)*

**Escena 7 — Cédula (I, 1:20)**
«El Capturista abre la cédula de Ciervos Azules contra Colibríes de Oro: alineaciones, goles con minuto,
tarjetas y el marcador. Al terminar la envía. Ahora el árbitro central, que tiene su propia cuenta, ve el
partido en sus designaciones, revisa alineaciones y eventos y valida la cédula. Esa validación es lo que hace
oficial el resultado. La base de datos aplica seguridad por filas: el árbitro solo puede leer la cédula de los
partidos que tiene designados.»

**Escena 8 — Resultado en el portal (I, 0:40)**
«Sin hacer nada más, el resultado ya aparece en el portal y la tabla de Femenil se recalcula con los
desempates del reglamento.»

**Escena 9 — Liguilla (G, 0:50)**
«En Libre la fase regular ya terminó. La tabla deja el corte claro entre el octavo, Cantera Norte con cinco
puntos, y el noveno, Estrella Polar con cuatro. Con un clic SIGLIM genera la liguilla: ocho clasificados,
primero contra octavo, segundo contra séptimo, a partido único y penales directos si hay empate, como lo
definió la liga.»

**Escena 10 — Comisión y disciplina (I, 0:40)**
«La Comisión de Arbitraje puede cambiar la designación que propuso el sistema. Y el módulo de disciplina lleva
expedientes, resoluciones y la lista pública de castigados, que también se publica en el portal.»

**Escena 11 — Reportes y auditoría (L, 0:35)**
«Por último, los reportes: cualquier listado se exporta a PDF o a Excel en menos de un segundo. Y cada cambio
importante queda en la bitácora de auditoría: quién, cuándo y qué.»

**Escena 12 — Cierre (L, 0:25)**
«SIGLIM está hecho con React y TypeScript en el frontend, Spring Boot en el backend y PostgreSQL en Supabase,
con seguridad por filas y documentos en Amazon S3. Lo desarrollamos en cuatro sprints de Scrum. Gracias.»

---

## 3. Lista de control de la grabación

- [ ] Escena 0 completa y ensayo 0.9 sin fallos.
- [ ] `.env` de backend y frontend apuntan a local (comprobar la URL en la pestaña de red antes de grabar).
- [ ] Fecha 1 de Femenil del **compartido** sigue en `BORRADOR` al terminar (consulta en §4).
- [ ] Cada escena grabada y revisada (audio, que no se vean correos completos ni llaves en pantalla).
- [ ] Video unido, 10:00 ± 0:20, exportado en MP4 1080p.
- [ ] Subido donde lo pida el profesor antes del cierre del 7 dic.

## 4. Comprobación final del compartido (solo lectura)

```sql
select j.estado_publicacion, p.estado, count(*)
from siglim.jornadas j join siglim.partidos p on p.jornada_id = j.id
where j.fecha_id = '5eed0027-0000-4000-8000-000000000001'
group by 1, 2;
-- Esperado: BORRADOR | PROGRAMADO | 3
```
