import { formatearFechaCorta, formatearHora } from '@/features/canchas/fechas'
import { FilasCargando, MarcoSeccion, MensajeSeccion } from '@/features/inicio/MarcoSeccion'
import { useProgramacionPublica } from '@/features/portal/api'
import type { PartidoPublico } from '@/features/portal/tipos'

/** Partidos que muestra Inicio; el resto está en la programación completa. */
export const PARTIDOS_EN_INICIO = 6

type Props = {
  /** Solo los partidos de estos equipos (F-08, «mis equipos»); sin él, todos los de la liga. */
  equipoIds?: readonly string[]
  titulo?: string
}

/** Partidos por jugar, del más próximo al más lejano, opcionalmente de ciertos equipos. */
export function partidosPorJugar(
  partidos: readonly PartidoPublico[],
  ahora: number,
  equipoIds?: readonly string[],
): PartidoPublico[] {
  return partidos
    .filter((partido) => new Date(partido.inicio).getTime() >= ahora)
    .filter(
      (partido) =>
        !equipoIds ||
        equipoIds.includes(partido.equipoLocal.id) ||
        equipoIds.includes(partido.equipoVisitante.id),
    )
    .sort((a, b) => new Date(a.inicio).getTime() - new Date(b.inicio).getTime())
}

/**
 * «Próximos partidos» de F-07 y F-08 (UI-002). Usa la programación publicada de la semana
 * (`GET /publico/programacion`, RF-082): es la que ya es oficial y no expone datos personales
 * (RF-056, RNF-012).
 */
export function ProximosPartidos({ equipoIds, titulo = 'Próximos partidos' }: Props) {
  const consulta = useProgramacionPublica({})
  const partidos = consulta.data
    ? partidosPorJugar(consulta.data.partidos, Date.now(), equipoIds).slice(0, PARTIDOS_EN_INICIO)
    : []

  return (
    <MarcoSeccion
      id="titulo-proximos-partidos"
      titulo={titulo}
      subtitulo="Programación publicada de esta semana."
      enlace={{ texto: 'Ver programación', ruta: '/' }}
    >
      {consulta.isPending && <FilasCargando etiqueta="Cargando partidos…" />}
      {consulta.isError && (
        <MensajeSeccion tono="error">No se pudo cargar la programación.</MensajeSeccion>
      )}
      {consulta.isSuccess && partidos.length === 0 && (
        <MensajeSeccion>
          {equipoIds
            ? 'Tus equipos no tienen partidos publicados por jugar esta semana.'
            : 'No hay partidos publicados por jugar esta semana.'}
        </MensajeSeccion>
      )}
      {partidos.length > 0 && (
        <ul className="divide-y divide-border">
          {partidos.map((partido) => (
            <li
              key={partido.id}
              className="grid gap-x-4 gap-y-1 px-4 py-3 sm:grid-cols-[9.5rem_minmax(0,1fr)]"
            >
              <p className="whitespace-nowrap font-mono text-mono-data tabular-nums text-text-main">
                <time dateTime={partido.inicio}>
                  {formatearFechaCorta(partido.inicio)} · {formatearHora(partido.inicio)}
                </time>
              </p>
              <div className="min-w-0">
                <p className="text-label-md text-text-main">
                  {partido.equipoLocal.nombre}
                  <span className="px-1.5 text-body-sm text-text-muted">vs</span>
                  {partido.equipoVisitante.nombre}
                </p>
                <p className="text-body-sm text-text-muted">
                  {partido.categoria.nombre} · {partido.grupo.nombre} · {partido.cancha.nombre}
                  {partido.sede ? ` (${partido.sede})` : ''}
                </p>
              </div>
            </li>
          ))}
        </ul>
      )}
    </MarcoSeccion>
  )
}
