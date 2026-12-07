# Lista de verificación del día — Presentación final SIGLIM

| Campo | Valor |
| --- | --- |
| Tarea | T-05.4 (SCRUM-325) · T-05 (SCRUM-197) |
| Presentación | Miércoles 9 dic 2026, 10:30 · Liga 3 – Leo · 15 min demo + 10 min P&R + 5 min evaluación |
| Guion | [`guion-demo.md`](guion-demo.md) (manda en caso de diferencia) |
| Apoyo | Diapositivas «SIGLIM — Presentación final (9 dic 2026)» · Banco de P&R (doc compartido) |

**Reglas que no se rompen**
1. La fecha 1 de Femenil («Temporada Demo 2027») se queda en **BORRADOR** hasta la demo. En el compartido, antes del 9, solo se consulta.
2. La calendarización de Libre no se vuelve a generar. La liguilla de Libre se genera **en vivo** y la hace el **Programador** (`competencias.fase:EDITAR`; el Presidente no puede).
3. El backend tiene que estar corriendo toda la demo: `InicioPartidosService` (cada minuto) es la tarea que pone el partido en `EN_CURSO`.

## 1. Martes 8 dic, ensayo en local (responsable: Leonardo)

- [ ] `supabase start` levanta en la PC de Leonardo. Si no, se usa el plan alterno de la escena 0 de `guion-video.md`.
- [ ] Migraciones, semilla, las 8 cuentas y la designación de +arbitro cargadas en local.
- [ ] Ensayo completo cronometrado con los tres integrantes, según el reparto (G: apertura, portal y liguilla · L: programación, aprobación, reporte y cierre, maneja el teclado · I: cédula, resultado y tabla, arquitectura durante la espera).
- [ ] En local, comprobar que **reasignar la fecha 1 regenera sobre el borrador** sin duplicar partidos.
- [ ] Comprobar en local que la liguilla de Libre se genera con +programador: 8 clasificados, 1.º vs 8.º; el corte 8.º/9.º es Cantera Norte 5 pts / Estrella Polar 4 pts.
- [ ] Grabar el plan B en `docs/presentacion/plan-b/` con los nombres de [`guion-demo.md` §5](guion-demo.md#5-plan-b): `asignacion.mp4`, `aprobacion.mp4`, `cedula.mp4`, `tabla.mp4`, `liguilla.mp4`, `reporte.pdf` y `reporte.xlsx`, más las capturas `B1`–`B8`. Copiarlos también a una USB.
- [ ] Bajar el PDF de las diapositivas (respaldo si no hay red).

## 2. Martes 8 dic, noche: consultas de solo lectura al compartido

Supabase SQL Editor, esquema `siglim`. **Solo `SELECT`.**

```sql
-- La fecha 1 de Femenil sigue en borrador (esperado: BORRADOR | PROGRAMADO | 3; misma consulta que guion-video.md §4)
select j.estado_publicacion, p.estado, count(*)
from siglim.jornadas j join siglim.partidos p on p.jornada_id = j.id
where j.fecha_id = '5eed0027-0000-4000-8000-000000000001'
group by 1, 2;
-- La liguilla aún no existe (esperado: 0)
select count(*) from siglim.fases;
```

- [ ] Resultados como se esperan. Si algo cambió, avisar al equipo y decidir antes de dormir: plan B o fecha 2.

## 3. Miércoles 9 dic, de 9:30 a 10:15, en el salón

**Equipo y red**
- [ ] Laptop conectada a la corriente, con el modo de suspensión apagado y las notificaciones en silencio.
- [ ] Red: Wi-Fi de la escuela con el hotspot del celular como respaldo. Abrir el portal del compartido para probarla.
- [ ] Proyector a 1920×1080 o espejo, con el zoom de Chrome al 100 %.

**Arranque** (en este orden)
- [ ] `backend/.env` apunta al **compartido**, no al local.
- [ ] Backend: `mvnw.cmd spring-boot:run` → la bitácora muestra `Started` y no hay errores de las tareas programadas.
- [ ] Frontend: `npx.cmd vite` → http://localhost:5173 abre.
- [ ] Hora del sistema correcta (la tarea compara contra la hora del partido).

**Ventanas** (abrirlas en este orden; vienen de [`guion-demo.md` §2](guion-demo.md#2-ventanas-y-cuentas-abiertas-antes-de-empezar-en-este-orden) y §3)

| Ventana | Cuenta | Pantalla inicial | Paso del guion |
| --- | --- | --- | --- |
| V1 | Sin sesión (portal) | `http://localhost:5173/` | 1:00–2:30 portal · 6:15–6:30 calendario · 9:15–10:00 resultados y tabla |
| V2 | `+programador` | `/app/programacion/jornadas` (Demo 2027, Femenil, fecha 1) | 2:30–4:30 asignar y enviar la fecha 1 |
| V3 | `+presidente` | `/app/programacion/jornadas` (bandeja de revisión) | 4:30–5:15 aprobar la fecha |
| V4 | `+capturista` | `/app/cedulas` | 6:30–8:30 capturar y enviar la cédula |
| V5 | `+arbitro` (Árbitro Prueba) | `/app/mis-designaciones` | 8:30–9:15 validar la cédula |
| V6 | `+programador` (segunda ventana del perfil de V2) | `/app/partidos/tabla` (Libre) | 10:00–12:00 generar la liguilla |
| V7 | Admin (institucional) | `/app/administracion/reportes` | 12:00–13:30 exportar el reporte |
| V8 | Diapositivas en pantalla completa | Lámina 1 | 0:00–1:00 apertura · 5:15–6:15 lámina 2 · 13:30–15:00 láminas 3 y 4 · plan B |

- [ ] Cada cuenta tiene su perfil de Chrome o su ventana de incógnito, para que las sesiones no se pisen (V2 y V6 comparten el de `+programador`).
- [ ] Sesión iniciada **en la cuenta de la tabla**. Comprobar el nombre en el menú de usuario de cada ventana.
- [ ] Cada ventana está en su pantalla inicial, con el filtro de Temporada Demo 2027 ya puesto.
- [ ] V8: lámina 2 (arquitectura) lista para Isra.

**Justo antes de empezar**
- [ ] Repetir las dos consultas de la §2: BORRADOR y 0 fases.
- [ ] Cronómetro a la vista de Leonardo.

## 4. Durante la demo, puntos de control

| Momento | Ventana | Qué debe verse | Si no se ve |
| --- | --- | --- | --- |
| Asignación de la fecha 1 | V2 `+programador` | 3 partidos de Femenil con cancha, horario y central, sin conflictos | Enviar la asignación que ya estaba en borrador; si tampoco, `asignacion.mp4` |
| Aprobación del Presidente | V3 `+presidente` | Fecha publicada y visible en el portal (V1) | `aprobacion.mp4` |
| Espera (~1 min) | V8 lámina 2 | Isra explica la arquitectura; el partido pasa a `EN_CURSO` | A los 2 min: ¿backend vivo (`/actuator/health`)? Reiniciarlo. A los 4 min: `cedula.mp4` y saltar a la liguilla |
| Cédula | V4 `+capturista` | Ciervos Azules vs Colibríes de Oro se abre (no responde `409 RF-127`) y se envía | `cedula.mp4` |
| Validación | V5 `+arbitro` | Alineaciones y eventos visibles; cédula `APROBADA` | `cedula.mp4` |
| Resultado y tabla | V1 portal | Resultado 2–1 y tabla de Femenil recalculada | `tabla.mp4` |
| Liguilla | V6 `+programador` | Llaves 1.º vs 8.º… en Libre | `liguilla.mp4` |
| Reporte | V7 Admin | Descarga el PDF o el Excel en menos de 10 s | Abrir `reporte.pdf` o `reporte.xlsx` |

**Plan B general:** si falla la red o Supabase por más de 30 s, Leonardo cambia a la carpeta `plan-b/` y se narra sobre el clip. No se depura en vivo.

## 5. Después

- [ ] Detener el backend y el frontend. Si se abrió una regla de firewall, quitarla.
- [ ] Anotar las preguntas que no estaban en el banco (para el cierre del sprint).
