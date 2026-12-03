import { useState } from 'react'
import { ClipboardCheck, FileCheck2, Gavel, History, Scale, Trophy } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { Insignia } from '@/components/ui/Insignia'
import { useResultadosPartido } from '@/features/partidos/api'
import { ModalCorregirResultado } from '@/features/partidos/ModalCorregirResultado'
import { CORREGIR_RESULTADO, textoMarcador } from '@/features/partidos/resultado'
import type { PartidoDetalle, VersionResultado } from '@/features/partidos/tipos'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { formatearFechaHora } from '@/features/temporadas/fechas'

type Props = {
  partido: PartidoDetalle
  /** Solo se piden las versiones mientras la pestaña está visible. */
  activa: boolean
}

/**
 * Resultado oficial y sus versiones (F-25, RF-052, RN-024, H-28.2, DEC-301). La vigente es la que cuenta en
 * la tabla; las anteriores se conservan y se muestran como reemplazadas. Con
 * `disciplina.expediente:RESOLVER`, «Corregir resultado» abre la corrección por resolución.
 */
export function PestanaResultadoPartido({ partido, activa }: Props) {
  const consulta = useResultadosPartido(partido.id, activa)
  const [corrigiendo, setCorrigiendo] = useState(false)

  if (consulta.isPending) {
    return <EstadoCarga etiqueta="Cargando el resultado…" filas={3} columnas={2} />
  }

  if (consulta.isError) {
    return <ErrorConsulta error={consulta.error} onReintentar={() => void consulta.refetch()} />
  }

  const vigente = consulta.data.find((version) => version.vigente)
  const anteriores = consulta.data.filter((version) => !version.vigente)

  if (!vigente) {
    return (
      <EstadoVacio
        icono={Trophy}
        titulo="Todavía no hay resultado oficial"
        descripcion="El resultado se oficializa cuando el árbitro aprueba la cédula del partido. Después solo se corrige con una resolución disciplinaria."
      />
    )
  }

  return (
    <div className="flex flex-col gap-4">
      <section
        aria-labelledby="titulo-resultado-vigente"
        className="flex flex-col gap-4 rounded-lg border border-border bg-surface p-4 sm:p-5"
      >
        <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
          <div className="flex min-w-0 flex-col gap-2">
            <h2 id="titulo-resultado-vigente" className="flex items-center gap-2 text-headline-sm text-text-main">
              <Trophy aria-hidden="true" className="size-5 shrink-0 text-text-muted" />
              Resultado oficial
            </h2>
            <div className="flex flex-wrap gap-2">
              <Insignia variante="exito">Vigente · versión {vigente.version}</Insignia>
              {vigente.version > 1 && (
                <Insignia variante="informacion" icono={FileCheck2}>
                  Corregido por resolución
                </Insignia>
              )}
              {vigente.porDefault && (
                <Insignia variante="advertencia" icono={Gavel}>
                  Por default
                </Insignia>
              )}
            </div>
          </div>
          <ConPermiso permiso={CORREGIR_RESULTADO}>
            <Button variante="secundario" onClick={() => setCorrigiendo(true)} className="w-full shrink-0 whitespace-nowrap sm:w-auto">
              <Scale aria-hidden="true" className="size-4 shrink-0" />
              Corregir resultado
            </Button>
          </ConPermiso>
        </div>

        <Marcador partido={partido} version={vigente} />

        <DatosVersion version={vigente} />
      </section>

      {anteriores.length > 0 && (
        <section aria-labelledby="titulo-versiones-anteriores" className="flex flex-col gap-3">
          <h2 id="titulo-versiones-anteriores" className="flex items-center gap-2 text-headline-sm text-text-main">
            <History aria-hidden="true" className="size-5 shrink-0 text-text-muted" />
            Versiones anteriores
            <span className="rounded-sm bg-border px-1.5 font-mono text-label-sm tabular-nums text-text-main">
              {anteriores.length}
            </span>
          </h2>
          <p className="text-body-md text-text-muted">
            Se conservan como evidencia; ya no cuentan en la tabla de posiciones.
          </p>
          <ol className="flex flex-col divide-y divide-border rounded-lg border border-border bg-surface">
            {anteriores.map((version) => (
              <li key={version.id} className="flex flex-col gap-3 p-4 sm:p-5">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-label-md text-text-main">Versión {version.version}</span>
                  <Insignia variante="neutra">Reemplazada</Insignia>
                  {version.porDefault && (
                    <Insignia variante="advertencia" icono={Gavel}>
                      Por default
                    </Insignia>
                  )}
                </div>
                <p className="break-words text-body-md text-text-main">
                  {partido.equipoLocal.nombre}{' '}
                  <span className="whitespace-nowrap rounded-sm bg-background px-1.5 py-0.5 font-mono text-mono-data tabular-nums">
                    {textoMarcador(version)}
                  </span>{' '}
                  {partido.equipoVisitante.nombre}
                </p>
                <DatosVersion version={version} />
              </li>
            ))}
          </ol>
        </section>
      )}

      {corrigiendo && (
        <ModalCorregirResultado partido={partido} vigente={vigente} onCerrar={() => setCorrigiendo(false)} />
      )}
    </div>
  )
}

function Marcador({ partido, version }: { partido: PartidoDetalle; version: VersionResultado }) {
  const hayPenales = version.penalesLocal !== null && version.penalesVisitante !== null

  return (
    <div className="flex flex-col items-center gap-1.5 border-t border-border pt-4">
      <p className="sr-only">
        {partido.equipoLocal.nombre} {version.golesLocal}, {partido.equipoVisitante.nombre} {version.golesVisitante}
        {hayPenales && `; penales ${version.penalesLocal} a ${version.penalesVisitante}`}
      </p>
      <div
        aria-hidden="true"
        className="flex w-full flex-col items-center gap-2 text-center sm:grid sm:grid-cols-[1fr_auto_1fr] sm:gap-6"
      >
        <span className="min-w-0 text-balance break-words text-headline-sm text-text-main sm:text-right">
          {partido.equipoLocal.nombre}
        </span>
        <span className="whitespace-nowrap rounded-md bg-surface-dark px-3 py-1 font-mono text-mono-score tabular-nums text-on-surface-dark">
          {version.golesLocal} – {version.golesVisitante}
        </span>
        <span className="min-w-0 text-balance break-words text-headline-sm text-text-main sm:text-left">
          {partido.equipoVisitante.nombre}
        </span>
      </div>
      {hayPenales && (
        <p
          aria-hidden="true"
          className="rounded-md bg-background px-2 py-0.5 font-mono text-mono-data tabular-nums text-text-muted"
        >
          Penales {version.penalesLocal} – {version.penalesVisitante}
        </p>
      )}
    </div>
  )
}

/** Origen, motivo, fecha y autor de una versión. */
function DatosVersion({ version }: { version: VersionResultado }) {
  const porResolucion = version.origen === 'RESOLUCION'
  const Icono = porResolucion ? Scale : ClipboardCheck

  return (
    <dl className="grid gap-3 text-body-md sm:grid-cols-[auto_1fr] sm:gap-x-6 sm:gap-y-2">
      <dt className="text-label-sm uppercase tracking-wide text-text-muted sm:pt-0.5">Origen</dt>
      <dd className="flex items-center gap-1.5 text-text-main">
        <Icono aria-hidden="true" className="size-4 shrink-0 text-text-muted" />
        {porResolucion
          ? version.resolucion?.folio
            ? `Resolución del expediente ${version.resolucion.folio}`
            : 'Resolución disciplinaria'
          : 'Cédula aprobada por el árbitro'}
      </dd>
      <dt className="text-label-sm uppercase tracking-wide text-text-muted sm:pt-0.5">Motivo</dt>
      <dd className="whitespace-pre-line break-words text-text-main">{version.motivo}</dd>
      <dt className="text-label-sm uppercase tracking-wide text-text-muted sm:pt-0.5">Registro</dt>
      <dd className="text-text-muted">
        <span className="font-mono tabular-nums">{formatearFechaHora(version.registradoEn)}</span>
        {' · '}
        {version.registradoPor ? (version.registradoPor.nombre ?? 'Usuario de la liga') : 'Sistema'}
      </dd>
    </dl>
  )
}
