# Prueba de aceptación · T-05.2 Recorrido completo del flujo central con evidencias

| Campo | Valor |
| --- | --- |
| Tarea | T-05 (SCRUM-197) · subtarea T-05.2 (SCRUM-323) · Sprint 4 |
| Flujo | Portal público → programación de la fecha (Programador) → captura de cédula (Capturista) → aprobación (árbitro central) → resultado oficial |
| Versión probada | `develop` en `d9f7f62` (PR #267, semilla T-05.1) |
| Fecha | 2026-12-06, de 09:28 a 09:44 |
| Ejecutó | Leonardo López, con Claude operando el navegador; Leonardo inició sesión en cada cuenta |
| Resultado global | **Aprobado con defectos**: el flujo llega de punta a punta y el resultado queda oficial; se registran 3 defectos (sección 5) |

## 1. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos | Supabase compartido (proyecto `SIGLIM`), con la semilla de T-05.1 cargada («Temporada Demo 2027» ACTIVA) |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080`, sobre `develop` en `d9f7f62` |
| Frontend | `npm run dev` en `http://localhost:5173` |
| Navegador | Google Chrome de Leonardo (Claude in Chrome) |

**Por qué este entorno.** La organización de Supabase está en el plan Free (sin ramas de preview) y
no hay `supabase/config.toml`, así que no existe una base aislada: «local» es el backend local contra
la base compartida. La **fecha 1 de Femenil se reserva para la demostración del 9-dic**
(ver `claude/notas-guion-t05-4.md`): si se envía y publica hoy, el día 9 ya no habría una fecha
pasada con la cual abrir la cédula (`409 RF-127`). Por eso el recorrido se partió en dos:

- **Tramo A (temporada demo):** portal y programación de la fecha 1 **hasta la asignación en borrador, sin enviarla**.
- **Tramo B (temporada cerrada «Temporada 2026–2027»):** cédula → aprobación → resultado, sobre el partido
  CamiloSextos Lobos vs. CamiloSextos Toros (25-nov, `EN_CURSO`, cédula `EN_CAPTURA` sobrante de pruebas anteriores).

## 2. Preparación de datos (Tramo B)

Hecha por SQL en el compartido el 6-dic, sin tocar la temporada demo:

| Cambio | Motivo |
| --- | --- |
| Designación de **Árbitro de prueba** (`+arbitro`, cuenta activa, rol ARBITRO/PROPIO) como central vigente del partido | El partido no tenía árbitro y los 6 árbitros de la semilla no tienen cuenta en Auth; sin central, solo la Comisión aprueba y solo con el plazo de 48 h vencido (`409 RF-124`) |
| 6 jugadores de prueba (3 por equipo, «… Prueba T05», CURP `TEST000101HMNTCAP1`–`6`) con registro ACTIVO en «Temporada 2026–2027», documentos aprobados y consentimiento (como la semilla) | Lobos solo tenía un jugador, con sanción vigente (`RF-020`), y Toros ninguno: no había alineación posible (`VAL-020`) |

Se identifican por el CURP `TEST000101HMNTCAP%` y por el motivo «T-05.2» en la auditoría.

## 3. Escenarios

| # | Cuenta | Paso | Esperado | Obtenido | Evidencia |
| --- | --- | --- | --- | --- | --- |
| P1 | (pública) | Abrir el portal | Programación de la semana de la temporada activa | Se muestra «Temporada Demo 2027», pero incluye partidos `EN_CURSO` de temporadas cerradas (DEF, sección 5) | `P1-portal-programacion.png` |
| P2 | +programador | F-22 «Por fecha», fecha 1 → «Asignar pendientes» | 3 partidos de Femenil con cancha, horario y árbitro central, sin conflictos, en BORRADOR | Así: Cancha 1 (demo), sáb 08:00–14:00; centrales Árbitro Prueba y Martín Aguilar. **No se envió la fecha** | `P2-fecha1-asignada-borrador.png` |
| P3 | +capturista | Captura: alineaciones 3 + 3, marcador 2–1, gol de Andrés | La cédula queda lista para enviarse | Así; el gol quedó sin minuto (sección 5) | `P3-cedula-capturada.png` |
| P4 | +capturista | «Enviar a validación» | `PENDIENTE_VALIDACION`, edición bloqueada, plazo de 48 h | Así: plazo al 8-dic 09:39 | `P4-cedula-enviada.png` |
| P5 | +arbitro | Bandeja «Cédulas por validar» | La cédula en «En plazo» con acción Validar | Así; la columna Capturista sale «—» (sección 5) | `P5-bandeja-arbitro.png` |
| P6 | +arbitro | Validación → «Aprobar cédula» | Confirmación con el marcador | Así; pero alineaciones y eventos aparecen vacíos (sección 5) | `P6-confirmar-aprobacion.png` |
| P7 | +arbitro | «Aprobar y oficializar» | Cédula APROBADA, partido FINALIZADO, resultado oficial | Así. En BD: resultado 2–1, `origen = CEDULA`, vigente, versión 1 | `P7-cedula-aprobada.png` |
| P8 | (pública) | Portal › Resultados | Solo resultados de la temporada activa | Correcto: el 2–1 es de la temporada cerrada y no aparece; sí está en `v_publica_resultados` | `P8-portal-resultados.png` |

## 4. Hallazgos para la demostración (T-05.4)

- «Asignar pendientes» **guarda** la asignación en la BD (borrador, sin publicar); no es solo una vista previa.
- La asignación automática de la fecha 1 dejó a **Árbitro Prueba** (`+arbitro`, con cuenta) como central de
  Ciervos Azules vs. Colibríes de Oro: ese partido permite cerrar en vivo el tramo cédula → resultado el 9-dic.
- Recordatorios de T-05.1: backend corriendo durante la demo y esperar ~1 min tras la aprobación del Presidente.

## 5. Defectos encontrados

| Id propuesto | Severidad | Descripción | Causa |
| --- | --- | --- | --- |
| DEF-15 | Alta (se ve en la demo) | La validación del árbitro muestra «Sin jugadores alineados» y «Sin eventos capturados», aunque hay 6 alineados y 1 gol | RLS: `registros_leer` solo deja ver registros de clubes visibles o del titular; el árbitro (PROPIO, sin club) no los ve y los `JOIN` de `CedulaRepository.alineaciones()`/`eventos()` descartan las filas |
| DEF-16 | Media | El portal (Programación) muestra bajo la temporada activa partidos `EN_CURSO` de temporadas cerradas | Por investigar: la vista de programación no filtra por temporada activa como sí lo hace Resultados |
| DEF-17 | Baja | La bandeja muestra «Capturista: —» y el gol quedó sin minuto | Por confirmar: probable RLS en `perfiles` (mismo patrón que DEF-15); el minuto se repetirá a mano antes de reportarlo |

## 6. Limpieza posterior (opcional)

Los datos del Tramo B quedan en la temporada cerrada y no aparecen en el portal. Si se quieren
borrar, buscar las personas con CURP `TEST000101HMNTCAP%` y la designación con motivo «T-05.2».
