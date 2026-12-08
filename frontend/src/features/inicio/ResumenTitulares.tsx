import { Link } from 'react-router'
import { ArrowRight } from 'lucide-react'
import { Insignia } from '@/components/ui/Insignia'
import { formatearFechaCorta, formatearHora } from '@/features/canchas/fechas'
import { FilasCargando, MarcoSeccion, MensajeSeccion } from '@/features/inicio/MarcoSeccion'
import {
  useMiInformacion,
  useTitularesMiInformacion,
} from '@/features/registros/mi-informacion/api'
import type { MiInformacion, PartidoPropio, Titular } from '@/features/registros/mi-informacion/tipos'
import { RUTA_MI_INFORMACION } from '@/features/registros/rutas'

/** Próximo partido de cualquiera de los registros vigentes del titular. */
export function proximoPartido(informacion: MiInformacion): PartidoPropio | undefined {
  return informacion.registros
    .flatMap((registro) => registro.proximosPartidos)
    .sort((a, b) => new Date(a.inicio).getTime() - new Date(b.inicio).getTime())[0]
}

function rutaTitular(personaId: string): string {
  return `${RUTA_MI_INFORMACION}?${new URLSearchParams({ persona: personaId }).toString()}`
}

function FilaTitular({ titular }: { titular: Titular }) {
  const consulta = useMiInformacion(titular.personaId)
  const informacion = consulta.data
  const partido = informacion ? proximoPartido(informacion) : undefined
  const sancionesVigentes = informacion?.sanciones.filter(({ estado }) => estado === 'VIGENTE') ?? []

  return (
    <li className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:items-center sm:justify-between">
      <div className="min-w-0">
        <p className="text-label-md text-text-main">
          {titular.esPropia ? 'Tu información' : titular.nombre}
        </p>
        {consulta.isPending && <p className="text-body-sm text-text-muted">Cargando…</p>}
        {consulta.isError && (
          <p role="alert" className="text-body-sm text-error-strong">
            No se pudo consultar.
          </p>
        )}
        {informacion && (
          <div className="mt-1 flex flex-col items-start gap-1.5">
            <p className="text-body-md text-text-muted">
              {partido ? (
                <>
                  Próximo partido:{' '}
                  <span className="text-text-main">
                    {partido.local.nombre} vs {partido.visitante.nombre}
                  </span>
                  ,{' '}
                  <time dateTime={partido.inicio} className="font-mono text-mono-data tabular-nums">
                    {formatearFechaCorta(partido.inicio)} · {formatearHora(partido.inicio)}
                  </time>
                </>
              ) : (
                'Sin partidos programados.'
              )}
            </p>
            {sancionesVigentes.length > 0 && (
              <Insignia variante="error">
                {sancionesVigentes.length === 1
                  ? '1 sanción vigente'
                  : `${sancionesVigentes.length} sanciones vigentes`}
              </Insignia>
            )}
          </div>
        )}
      </div>
      <Link
        to={rutaTitular(titular.personaId)}
        className="inline-flex min-h-11 shrink-0 items-center gap-1.5 text-label-md text-primary hover:text-primary-hover"
      >
        Ver detalle
        <ArrowRight aria-hidden="true" className="size-4" />
      </Link>
    </li>
  )
}

/**
 * Resumen de «Mi información» en Inicio para el jugador o su tutor (F-35, DEC-147, [PROPUESTA]):
 * próximo partido y sanciones vigentes de cada titular, con el enlace a su detalle.
 */
export function ResumenTitulares() {
  const consulta = useTitularesMiInformacion()
  const titulares = consulta.data?.titulares ?? []

  return (
    <MarcoSeccion id="titulo-mi-informacion" titulo="Mi información">
      {consulta.isPending && <FilasCargando filas={1} etiqueta="Cargando tu información…" />}
      {consulta.isError && (
        <MensajeSeccion tono="error">No se pudo cargar tu información.</MensajeSeccion>
      )}
      {consulta.isSuccess && titulares.length === 0 && (
        <MensajeSeccion>
          Tu cuenta aún no está vinculada a un jugador. Pide a la Secretaría de la Liga que la vincule.
        </MensajeSeccion>
      )}
      {titulares.length > 0 && (
        <ul className="divide-y divide-border">
          {titulares.map((titular) => (
            <FilaTitular key={titular.personaId} titular={titular} />
          ))}
        </ul>
      )}
    </MarcoSeccion>
  )
}
