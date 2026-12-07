// T-05.3 (SCRUM-324) — Carga del portal público contra RNF-002:
// p95 < 2 s con 300 usuarios simultáneos.
//
// Herramienta: autocannon (Node). Se eligió porque el equipo ya usa Node en el frontend,
// no requiere instalar binarios en Windows y permite registrar cada latencia para calcular
// el p95 exacto (el resumen de autocannon solo trae p90 y p97.5).
//
// Uso (backend local en :8080 apuntando al compartido):
//   cd scripts/rendimiento && npm install && node portal-carga.mjs > resultados-portal.json
// Variables opcionales: BASE (http://localhost:8080), CONEXIONES (300), DURACION (30 s).
// Solo hace GET a /api/v1/publico/**: no escribe nada en la base.
import autocannon from 'autocannon';

const BASE = process.env.BASE ?? 'http://localhost:8080';
const CONEXIONES = Number(process.env.CONEXIONES ?? 300);
const DURACION = Number(process.env.DURACION ?? 30);
const META_P95_MS = 2000;

/** Busca recursivamente el primer id de grupo en la respuesta de /temporada. */
function buscarGrupoId(nodo) {
  if (Array.isArray(nodo)) {
    for (const x of nodo) { const r = buscarGrupoId(x); if (r) return r; }
  } else if (nodo && typeof nodo === 'object') {
    if (typeof nodo.grupoId === 'string') return nodo.grupoId;
    for (const [k, v] of Object.entries(nodo)) {
      if (/^grupos?$/i.test(k)) {
        const lista = Array.isArray(v) ? v : [v];
        const g = lista.find((x) => x && typeof x.id === 'string');
        if (g) return g.id;
      }
      const r = buscarGrupoId(v); if (r) return r;
    }
  }
  return null;
}

function percentil(ordenadas, p) {
  if (ordenadas.length === 0) return null;
  const i = Math.ceil((p / 100) * ordenadas.length) - 1;
  return ordenadas[Math.min(Math.max(i, 0), ordenadas.length - 1)];
}

function medir(ruta) {
  return new Promise((resolver, rechazar) => {
    const latencias = [];
    const estados = {};
    const inst = autocannon({ url: BASE + ruta, connections: CONEXIONES, duration: DURACION, timeout: 30 },
      (err, res) => {
        if (err) return rechazar(err);
        latencias.sort((a, b) => a - b);
        const p95 = percentil(latencias, 95);
        resolver({
          ruta, conexiones: CONEXIONES, duracionS: DURACION,
          peticiones: latencias.length, errores: res.errors, timeouts: res.timeouts, estados,
          rps: res.requests.average,
          latenciaMs: { p50: percentil(latencias, 50), p90: percentil(latencias, 90), p95,
            p99: percentil(latencias, 99), max: latencias.at(-1) },
          cumpleRNF002: p95 !== null && p95 < META_P95_MS && res.non2xx === 0 && res.errors === 0,
        });
      });
    inst.on('response', (_c, codigo, _b, ms) => { latencias.push(ms); estados[codigo] = (estados[codigo] ?? 0) + 1; });
  });
}

const temporada = await fetch(BASE + '/api/v1/publico/temporada').then((r) => r.json());
const grupoId = buscarGrupoId(temporada);
const rutas = ['/api/v1/publico/temporada', '/api/v1/publico/programacion', '/api/v1/publico/resultados',
  '/api/v1/publico/comunicados', '/api/v1/publico/sanciones', '/api/v1/publico/equipos'];
if (grupoId) rutas.push(`/api/v1/publico/grupos/${grupoId}/tabla`, `/api/v1/publico/grupos/${grupoId}/estadisticas-jugador`);
else console.error('Aviso: no se encontró grupo en /temporada; se omiten tabla y estadísticas.');

const resultados = [];
for (const ruta of rutas) {
  console.error(`→ ${ruta} (${CONEXIONES} conexiones, ${DURACION} s)…`);
  const r = await medir(ruta);
  console.error(`   p95 = ${r.latenciaMs.p95} ms · ${r.peticiones} peticiones · estados ${JSON.stringify(r.estados)}`);
  resultados.push(r);
  await new Promise((s) => setTimeout(s, 5000)); // respiro entre rutas
}
console.log(JSON.stringify({ fecha: new Date().toISOString(), base: BASE, grupoId, resultados }, null, 2));
