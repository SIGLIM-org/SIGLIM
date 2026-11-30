import { Link } from 'react-router'
import { ArrowUpRight, Shield, User } from 'lucide-react'
import { nombreInvolucrado, nombrePartido, textoMinuto } from '@/features/disciplina/expedientes/etiquetas'
import type { Expediente } from '@/features/disciplina/expedientes/tipos'
import { formatearFechaHora } from '@/features/temporadas/fechas'

/**
 * Origen del expediente: la incidencia tal como se capturó en la cédula, su partido y los involucrados
 * (RF-057, RF-058). En un expediente manual, la descripción de los hechos.
 */
export function ResumenIncidencia({ expediente }: { expediente: Expediente }) {
  const { incidencia, partido, involucrados } = expediente
  const minuto = incidencia ? textoMinuto(incidencia.minuto) : null

  return (
    <section aria-labelledby="titulo-incidencia" className="flex flex-col gap-4 rounded-lg border border-border bg-surface p-4 sm:p-5">
      <h2 id="titulo-incidencia" className="text-headline-md text-text-main">
        {incidencia ? 'Incidencia de la cédula' : 'Hechos'}
      </h2>

      {incidencia ? (
        <div className="flex flex-col gap-3">
          <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-body-md">
            <span className="font-semibold text-text-main">{incidencia.tipo.nombre}</span>
            {minuto && <span className="font-mono text-mono-data tabular-nums text-text-muted">{minuto}</span>}
          </p>
          {partido && (
            <div className="flex flex-wrap items-baseline justify-between gap-2">
              <p className="flex flex-col gap-0.5">
                <span className="break-words text-body-md text-text-main">{nombrePartido(partido)}</span>
                <span className="font-mono text-mono-data tabular-nums text-text-muted">
                  {formatearFechaHora(partido.inicio)}
                </span>
              </p>
              <Link
                to={`/app/partidos/${encodeURIComponent(partido.id)}`}
                className="inline-flex min-h-11 items-center gap-1 rounded-md text-label-md text-primary underline-offset-4 hover:underline"
              >
                Ver partido
                <ArrowUpRight aria-hidden="true" className="size-4 shrink-0" />
              </Link>
            </div>
          )}
          <blockquote className="max-w-prose whitespace-pre-line break-words border-l border-border pl-3 text-body-md text-text-main">
            {incidencia.descripcion}
          </blockquote>
        </div>
      ) : (
        <p className="max-w-prose whitespace-pre-line break-words text-body-md text-text-main">
          {expediente.descripcion ?? 'Sin descripción.'}
        </p>
      )}

      <div className="flex flex-col gap-2">
        <h3 className="text-label-sm uppercase tracking-wide text-text-muted">Involucrados</h3>
        {involucrados.length === 0 ? (
          <p className="text-body-md text-text-muted">Este expediente no tiene involucrados registrados.</p>
        ) : (
          <ul className="flex flex-col divide-y divide-border rounded-md border border-border">
            {involucrados.map((involucrado) => {
              const esPersona = involucrado.personaId !== null
              const Icono = esPersona ? User : Shield
              return (
                <li
                  key={involucrado.personaId ?? involucrado.equipoId}
                  className="flex items-center gap-3 px-3 py-2.5"
                >
                  <Icono aria-hidden="true" className="size-4 shrink-0 text-text-muted" />
                  <span className="flex min-w-0 flex-col">
                    <span className={`break-words text-body-md ${involucrado.nombre ? 'text-text-main' : 'text-text-muted'}`}>
                      {nombreInvolucrado(involucrado)}
                    </span>
                    <span className="text-body-sm text-text-muted">{esPersona ? 'Jugador' : 'Equipo'}</span>
                  </span>
                </li>
              )
            })}
          </ul>
        )}
      </div>
    </section>
  )
}
