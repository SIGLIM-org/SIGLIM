# T-05.3 — Medición de tiempos del portal y de las operaciones internas

| Campo | Valor |
| --- | --- |
| Historia / tarea | T-05 (SCRUM-197) · T-05.3 (SCRUM-324) |
| Requisitos | RNF-002 (portal: p95 < 2 s con 300 usuarios simultáneos), RNF-016 (operaciones internas: p95 < 3 s; reporte < 10 s) |
| Fecha | 6 dic 2026, 23:00–23:30 (UTC-6) |
| Versión | `develop` en `2c145a7` |
| Entorno | Backend Spring Boot local (Windows, `:8080`) y frontend Vite (`:5173`) apuntando al Supabase compartido (plan Free, `us-east-1`), pool Hikari de 5 conexiones, datos de la semilla «Temporada Demo 2027» |
| Resultado | **RNF-016: cumple.** **RNF-002: cumple con 1 usuario; no cumple con 300 simultáneos en este entorno** (ver §4) |

## 1. Herramientas y justificación

| Medición | Herramienta | Por qué |
| --- | --- | --- |
| Carga del portal (RNF-002) | [autocannon](https://github.com/mcollina/autocannon) 8, script `scripts/rendimiento/portal-carga.mjs` | Pide concurrencia real (300 conexiones HTTP abiertas a la vez), corre con Node que el equipo ya usa, no requiere instalar binarios en Windows y deja registrar cada latencia para sacar el **p95 exacto** (su resumen solo trae p90 y p97.5). Alternativas descartadas: k6 y JMeter (instalación aparte y curva de aprendizaje para 1 h de tarea); el navegador (máximo 6 conexiones por host, no simula 300 usuarios). |
| Operaciones internas (RNF-016) y línea base de 1 usuario del portal | Chrome + `fetch` / `performance.now()` en la sesión real | Mide lo que vive el usuario: mismo token de Supabase, mismo proxy de Vite, autorización y RLS reales. 20 repeticiones secuenciales por operación (10 en el portal, 5 por formato en reportes); p95 por rango más cercano. El portal se midió con `cache: 'no-store'` para que el navegador no sirva su caché de 60 s. |

Solo se midieron **lecturas** y exportaciones; no se publicó ni modificó nada (la fecha 1 de Femenil sigue en borrador).

## 2. RNF-016 — Operaciones internas (cuenta Presidente, 1 usuario)

| Operación | n | Estado | p50 (ms) | p95 (ms) | Máx (ms) | Meta | ¿Cumple? |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `GET /temporadas` | 20 | 200 | 611 | 613 | 613 | < 3 s | Sí |
| `GET /clubes` | 20 | 200 | 611 | 613 | 613 | < 3 s | Sí |
| `GET /equipos` | 20 | 200 | 610 | 677 | 682 | < 3 s | Sí |
| `GET /canchas` | 20 | 200 | 608 | 611 | 611 | < 3 s | Sí |
| `GET /partidos` | 20 | 200 | 685 | 686 | 692 | < 3 s | Sí |
| `GET /auditoria` | 20 | 200 | 644 | 649 | 670 | < 3 s | Sí |
| Reporte REP-003 Tabla (JSON / Excel / PDF) | 5 c/u | 200 | 676 / 611 / 612 | 682 / 616 / 615 | 682 / 616 / 615 | < 10 s | Sí |
| Reporte REP-002 Resultados (JSON / Excel / PDF) | 5 c/u | 200 | 681 / 613 / 618 | 685 / 616 / 622 | 685 / 616 / 622 | < 10 s | Sí |
| Árbitro de prueba: `/yo`, `/notificaciones`, `/mis-designaciones` | 20 c/u | 200 | 621 / 678 / 643 | 1227 / 683 / 649 | 2090 / 684 / 674 | < 3 s | Sí |

Notas: `/registros-jugador`, `/arbitros`, `/jornadas` y `/usuarios` respondieron **403** a la Presidencia (473–543 ms): es la autorización por permisos, no un fallo, y se excluyen de la comparación. REP-010 Auditoría respondió **400** sin sus filtros obligatorios; queda fuera. El primer `/yo` (2 s) es el arranque en frío de la sesión.

**Conclusión RNF-016:** el peor p95 interno es 1.2 s (40 % de la meta) y la exportación más lenta 0.62 s (6 % de la meta de 10 s).

## 3. RNF-002 — Portal público

### 3.1 Línea base, 1 usuario (Chrome, sin caché, n = 10)

| Ruta `/api/v1/publico/…` | p50 (ms) | p95 (ms) |
| --- | --- | --- |
| `temporada` | 405 | 474 |
| `programacion` | 409 | 475 |
| `resultados` | 409 | 474 |
| `comunicados` | 473 | 540 |
| `sanciones` | 409 | 474 |
| `equipos` | 407 | 474 |
| `grupos/{id}/tabla` | 478 | 542 |
| `grupos/{id}/estadisticas-jugador` | 612 | 616 |

Con un usuario, todas las rutas cumplen con holgura (p95 ≤ 0.62 s).

### 3.2 Carga, 300 conexiones simultáneas (autocannon, 30 s por ruta)

Datos crudos: [`T-05-3-carga-portal-300.json`](T-05-3-carga-portal-300.json).

| Ruta | Respuestas 200 | Timeouts (30 s) | Peticiones/s | p50 (s) | p95 (s) | ¿Cumple? |
| --- | --- | --- | --- | --- | --- | --- |
| `temporada` | 373 | 0 | 12.4 | 15.3 | 24.6 | No |
| `programacion` | 138 | 162 | 4.6 | 24.5 | 29.5 | No |
| `resultados` | 1 | 299 | 0.04 | — | — | No |
| `comunicados`, `sanciones`, `equipos`, `tabla`, `estadisticas-jugador` | 0 | 300 c/u | 0 | — | — | No |

**Las filas a partir de `programacion` no son válidas por separado:** las peticiones que autocannon abandonó por timeout siguieron encoladas en el backend y contaminaron las rutas siguientes (5 s de pausa no bastaron para vaciar la cola). La medición representativa es la primera ruta.

## 4. Análisis de la causa (RNF-002)

1. **Capacidad.** Con 5 conexiones en el pool y ~0.4 s de base de datos por petición (línea base §3.1), el máximo teórico es 5 / 0.4 ≈ **12.5 peticiones/s**; autocannon midió **12.4**. El backend está limitado por el pool, no por CPU.
2. **Latencia bajo carga (ley de Little).** 300 peticiones en vuelo / 12.4 por segundo ≈ **24 s**, igual al p95 medido (24.6 s). Con esta capacidad, la meta de 2 s solo se sostiene hasta ~25 peticiones simultáneas.
3. **Por qué ~0.4 s por petición.** Las latencias crecen en escalones de ~67 ms (405 → 474 → 540 → 610 ms), compatibles con varias idas y vueltas secuenciales a Supabase en `us-east-1` desde Morelia. Incluso un 403 cuesta ~0.47 s, lo que apunta a consultas de autorización por petición. *Hipótesis por confirmar con trazas; no se perfiló el backend.*
4. **El entorno no es el de producción.** Backend en una PC de desarrollo, base remota en plan Free con pocas conexiones. RNF-002 se definió para el sistema desplegado (ERS §3.3.1), y el pendiente de despliegue sigue abierto.

## 5. Recomendaciones (para el backlog, no se implementan en T-05)

| # | Acción | Efecto esperado |
| --- | --- | --- |
| R1 | Caché en el servidor de las respuestas públicas (p. ej., Caffeine, 60 s, igual a `VIGENCIA_CACHE`) | Las 300 peticiones de una ruta caen a ~1 consulta por minuto; el p95 queda en milisegundos |
| R2 | Publicar el portal detrás de un proxy o CDN que respete el `Cache-Control: public, max-age=60` que ya envía `PortalController` | Igual que R1, sin código |
| R3 | Desplegar el backend en la misma región que Supabase y usar el pooler en modo transacción | Baja cada ida y vuelta de ~67 ms a pocos ms |
| R4 | Repetir la prueba con escalones (25, 50, 100, 300) y pausa ≥ 60 s entre rutas | Curva de capacidad sin contaminación entre rutas |

## 6. Cómo reproducir

```bash
# Backend en :8080. Solo lecturas sobre /api/v1/publico/**
cd scripts/rendimiento
npm install
node portal-carga.mjs > resultados-portal.json     # CONEXIONES=300 DURACION=30 por defecto
CONEXIONES=25 node portal-carga.mjs > r-25.json    # escalón de capacidad (R4)
```

Las mediciones internas se repiten en la consola de Chrome con una sesión iniciada, con el mismo bucle `fetch` + `performance.now()` (20 repeticiones por operación).
