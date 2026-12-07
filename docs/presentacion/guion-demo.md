# Guion de la demostración en vivo — SIGLIM (15 min)

| Campo | Valor |
| --- | --- |
| Tarea | T-05.4 (SCRUM-325) · Historia T-05 (SCRUM-197) |
| Fecha | Miércoles 9 dic 2026, 10:30 · Liga 3 – Leo · asisten los tres, vestimenta casual |
| Formato del profesor | Demo 15 min (solo lo más relevante y vistoso) · Preguntas 10 min · Evaluación 5 min |
| Entorno | **Proyecto compartido** de Supabase (`vxnbkurpqmjwrctwrrln`) + backend y frontend **locales** en la laptop de Leonardo, sobre `develop` `e2ad8ba` |
| Material de apoyo | Diapositivas (4–5 láminas), banco de preguntas (doc compartible), `checklist-dia.md`, carpeta `plan-b/` |

> Este guion reemplaza a `docs/pruebas/guion-demostracion.md` (v0.3.0, Sprint 3) para la presentación final.

## 0. Reglas de la demo

1. **La fecha 1 de Femenil solo se envía y se aprueba una vez: en la demo.** Hasta el 9 dic, en el compartido solo se
   consulta. Todo ensayo se hace en local (ver `guion-video.md` §0).
2. **El backend debe estar corriendo** toda la demo: la tarea `InicioPartidosService` (cada minuto) pasa los partidos
   a `EN_CURSO`. Sin ella no se abre la cédula (`409 RF-127`).
3. **La liguilla de Libre se genera una sola vez, en vivo.** No regenerar el calendario de Libre.
4. Todo corre en **una laptop** (la de Leonardo) conectada al proyector; Geovani e Isra hablan y Leonardo maneja el
   teclado durante sus tramos, o cambian de lugar (decidirlo en el ensayo). Ninguna cuenta comparte ventana: un
   perfil de Chrome por cuenta, ya con la sesión iniciada (V2 y V6 son dos ventanas del perfil de `+programador`).
5. No mostrar en pantalla `.env`, llaves, ni la consola del backend con datos de conexión.

## 1. Reparto

| Integrante | Rol en el equipo | Tramos | Preguntas que contesta |
| --- | --- | --- | --- |
| **Olvera Lobato David Geovani** (G) | Product Owner, requisitos | Apertura + portal público · Liguilla de Libre | Alcance, reglas de la liga, cambios de requisitos, lo que no entró |
| **López Meza Leonardo** (L) | Scrum Master, calidad | Programación automática + aprobación · Reporte y cierre · Opera el teclado | Proceso Scrum, pruebas, rendimiento (RNF-002/016), defectos |
| **Olvera Bucio Jose Israel** (I) | Arquitectura y datos | Cédula del árbitro · Resultado y tabla · Explicación técnica durante la espera | Arquitectura, BD, RLS, seguridad, despliegue |

## 2. Ventanas y cuentas (abiertas antes de empezar, en este orden)

| Ventana | Cuenta | Pestaña inicial |
| --- | --- | --- |
| V1 | Sin sesión (portal) | `http://localhost:5173/` |
| V2 | `+programador` | `/app/programacion/jornadas` (temporada Demo 2027, Femenil, fecha 1) |
| V3 | `+presidente` | `/app/programacion/jornadas` (bandeja de revisión) |
| V4 | `+capturista` | `/app/cedulas` |
| V5 | `+arbitro` (Árbitro Prueba) | `/app/mis-designaciones` |
| V6 | `+programador` (segunda ventana del mismo perfil que V2; la liguilla exige `competencias.fase:EDITAR`, que solo tiene el Programador) | `/app/partidos/tabla` (Libre) |
| V7 | Admin (institucional) | `/app/administracion/reportes` |
| V8 | Diapositivas en pantalla completa (para abrir y cerrar, y para el plan B) | Lámina 1 |

Todos los correos de prueba son `lopezmezaleonardo553+<rol>@gmail.com`.

## 3. Minuto a minuto

| Min | Quién | Ventana · ruta | Acción | Qué debe verse | Datos |
| --- | --- | --- | --- | --- | --- |
| 0:00–1:00 | G | V8 lámina 1 | Presentación del equipo y del problema | Portada | — |
| 1:00–2:30 | G | V1 `/` → `/calendario` → `/tabla` → `/resultados` | Recorrer el portal sin sesión | Temporada Demo 2027; tabla de Libre completa; Femenil sin partidos jugados | Libre: 10 equipos, 45 partidos |
| 2:30–4:30 | L | V2 `/app/programacion/jornadas` → fecha 1 Femenil → **Asignar** → revisión `/app/programacion/jornadas/fechas/:fechaId/revision` → **Enviar** | Volver a asignar en vivo sobre el borrador y enviar | Propuesta por categoría-grupo: local vs visitante, cancha, horario, árbitro central | Femenil, fecha 1 (5 y 6 dic), 3 partidos; Ciervos Azules vs Colibríes de Oro con Árbitro Prueba |
| 4:30–5:15 | L | V3 revisión de la fecha → **Aprobar** | Aprobar la fecha completa | Fecha PUBLICADA. **Anotar la hora**: EN_CURSO llega en ≤ 1 min | — |
| 5:15–6:15 | I | V8 lámina 2 (arquitectura) | **Mientras corre el minuto**: React + Spring Boot + PostgreSQL/Supabase, RLS, tarea cada minuto, S3 | Diagrama | — |
| 6:15–6:30 | I | V1 `/calendario` | Mostrar que la fecha 1 ya salió en el portal | Partidos de Femenil publicados | — |
| 6:30–8:30 | I | V4 `/app/cedulas` → `/app/partidos/:id/cedula` | Capturar la cédula de Ciervos vs Colibríes y enviarla | Partido EN_CURSO; alineaciones; 2–3 goles con minuto | Marcador sugerido 2–1 (decidir goleadores en el ensayo) |
| 8:30–9:15 | I | V5 `/app/mis-designaciones` → `/app/partidos/:id/validacion` → **Validar** | El árbitro revisa alineaciones/eventos y valida | Alineaciones y eventos visibles (DEF-15 corregido); cédula APROBADA | — |
| 9:15–10:00 | I | V1 `/resultados` → `/tabla` (Femenil) | Recargar | Resultado oficial 2–1; tabla de Femenil recalculada | — |
| 10:00–12:00 | G | V6 (`+programador`) `/app/partidos/tabla` → `/app/partidos/liguilla` → **Generar** | Explicar el corte y generar la liguilla | Corte 8.º Cantera Norte (5 pts) / 9.º Estrella Polar (4 pts); cruces 1.º vs 8.º, 2.º vs 7.º…, partido único, penales | Libre |
| 12:00–13:30 | L | V7 `/app/administracion/reportes` → exportar **PDF** (y Excel si sobra tiempo) | Descargar y abrir el archivo | Reporte generado en < 1 s | RNF-016: p95 interno ≤ 1.2 s; exportación ≈ 0.62 s |
| 13:30–14:30 | L | V8 lámina 3 (calidad y rendimiento) | Resultados de T-05: recorrido completo, RNF-016 cumple, RNF-002 con 1 usuario cumple; con 300 conexiones no, y por qué | Lámina | p95 1 usuario ≤ 0.62 s; 300 conexiones → p95 24.6 s (pool de 5 conexiones) |
| 14:30–15:00 | L | V8 lámina 4 (cierre) | Cierre e invitación a preguntas | Lámina | — |

**Holgura:** el tramo del portal (1:00–2:30) y el de rendimiento (13:30–14:30) se recortan si vamos tarde. Nunca se
recorta la cédula ni la liguilla.

## 4. Frases clave (para no improvisar los datos)

- **L, programación:** «La asignación toma los emparejamientos de toda la temporada y, fecha por fecha, asigna cancha,
  horario y árbitro central según disponibilidad y localía. El Programador puede cambiar cualquier cosa antes de enviar.»
- **L, aprobación:** «Una tarea del servidor revisa cada minuto qué partidos llegaron a su hora y los pone en curso.
  Nadie puede hacerlo a mano: así la cédula solo se abre cuando el partido realmente empezó.»
- **I, cédula:** «El árbitro solo puede leer las cédulas de los partidos que tiene designados: lo impone la base de
  datos con seguridad por filas, no solo la interfaz.»
- **G, liguilla:** «Ocho clasificados por categoría y grupo, primero contra octavo, partido único y penales directos.
  Así lo definió la liga el 3 de diciembre.»
- **L, rendimiento (honesto):** «Con 300 conexiones simultáneas no cumplimos el RNF-002 en este entorno gratuito; el
  cuello de botella es el pool de 5 conexiones. Dejamos cuatro recomendaciones: caché de 60 s, CDN, desplegar junto a
  la base y pruebas por escalones.»

## 5. Plan B

Material en `docs/presentacion/plan-b/` (llenarlo el 8 dic con el ensayo **local**):
capturas `B1`–`B8` y clips cortos (MP4, sin audio) de las escenas 5–9 del video, con estos nombres:

| Archivo | Escena del video | Contenido |
| --- | --- | --- |
| `asignacion.mp4` | 5 | Asignar la fecha 1 de Femenil y enviarla (`+programador`) |
| `aprobacion.mp4` | 6 | Aprobar la fecha (`+presidente`) y el partido en `EN_CURSO` |
| `cedula.mp4` | 7 | Captura (`+capturista`) y validación (`+arbitro`) de la cédula |
| `tabla.mp4` | 8 | Resultado oficial y tabla de Femenil en el portal |
| `liguilla.mp4` | 9 | Corte 8.º/9.º y generación de la liguilla de Libre (`+programador`) |
| `reporte.pdf`, `reporte.xlsx` | 11 | Archivos exportados en el ensayo |

| Falla | Señal | Qué hacer | Quién |
| --- | --- | --- | --- |
| Sin red o Supabase caído | El portal no carga o da error de conexión | Pasar a V8 y seguir el guion con los clips/capturas del plan B, narrando igual. Decirlo con naturalidad: «la red del salón no responde; esto es la misma operación grabada en nuestro entorno local». | L opera, cada quien narra su tramo |
| El partido no pasa a EN_CURSO tras 2 min | La cédula responde `409` | Revisar que el backend siga vivo (`/actuator/health`); si no, reiniciarlo (≈ 40 s) mientras I sigue explicando la arquitectura. Si a los 4 min no está, mostrar `cedula.mp4` y saltar a la liguilla. | L |
| La asignación automática falla en vivo | Error al asignar | Usar la asignación que ya estaba en borrador (3 partidos, 3 centrales): abrir revisión y **Enviar**. | L |
| La liguilla falla | Error al generar | Mostrar `liguilla.mp4` (o su captura) del ensayo local. | G |
| La exportación falla | No descarga | Abrir `reporte.pdf` o `reporte.xlsx` de `plan-b/`. | L |
| Se cierra una sesión | Pantalla de login | Iniciar sesión otra vez (contraseñas en el gestor del navegador, no escritas en pantalla). | L |

## 6. Después de la demo

- Lo que quedó en el compartido (fecha 1 publicada, cédula aprobada, liguilla de Libre) **se conserva** como evidencia.
- Registrar en `docs/pruebas/aceptacion/` cualquier falla observada y crear el defecto en Jira (Leonardo).
