import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { ArrowRight, CheckCircle2, Eye, Hourglass, MapPin, TimerOff } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { clasesBoton } from '@/components/ui/estilosBoton'
import { Insignia } from '@/components/ui/Insignia'
import { describirPlazo } from '@/features/partidos/cedula/plazo'
import type { CedulaBandeja } from '@/features/partidos/cedula/tipos'
import { formatearFechaHora } from '@/features/temporadas/fechas'

type Props = {
  fila: CedulaBandeja
  onAprobar: (fila: CedulaBandeja) => void
}

const CLASE_CELDA = 'flex min-w-0 flex-col gap-0.5 lg:table-cell lg:px-4 lg:py-3 lg:align-top'

/** Rótulo de la celda en la tarjeta del celular; en la tabla de escritorio lo da el encabezado. */
function Rotulo({ children }: { children: ReactNode }) {
  return (
    <span aria-hidden="true" className="text-label-sm uppercase tracking-wide text-text-muted lg:hidden">
      {children}
    </span>
  )
}

/**
 * Una cédula de la bandeja F-28 (H-17.3, RF-124, DEC-240): partido, inicio, marcador, capturista,
 * plazo y la acción que el backend permite a la sesión (DEC-222). En escritorio es una fila de tabla y
 * en el celular, una tarjeta.
 */
export function FilaBandejaCedula({ fila, onAprobar }: Props) {
  const { partido, marcador } = fila
  const nombre = `${partido.equipoLocal.nombre} vs. ${partido.equipoVisitante.nombre}`
  const plazo = fila.plazoVenceEn ? describirPlazo(fila.plazoVenceEn) : null
  const destino = `/app/partidos/${encodeURIComponent(partido.id)}/validacion`
  const conPenales = marcador.penalesLocal !== null && marcador.penalesVisitante !== null

  return (
    <tr className="grid grid-cols-2 gap-x-4 gap-y-3 border-b border-border p-4 last:border-b-0 lg:table-row lg:p-0">
      <th scope="row" className="col-span-2 text-left font-normal lg:table-cell lg:px-4 lg:py-3 lg:align-top">
        <div className="flex flex-col gap-1">
          <span className="break-words text-body-lg font-semibold text-text-main">{nombre}</span>
          <span className="break-words text-body-sm text-text-muted">
            {partido.categoria.nombre} · {partido.grupo.nombre} · Jornada{' '}
            <span className="font-mono tabular-nums">{partido.jornada.numero}</span>
          </span>
          <span className="flex items-start gap-1 break-words text-body-sm text-text-muted">
            <MapPin aria-hidden="true" className="mt-0.5 size-3.5 shrink-0" />
            {partido.cancha.nombre}
          </span>
        </div>
      </th>
      <td className={CLASE_CELDA}>
        <Rotulo>Inicio</Rotulo>
        <span className="font-mono text-mono-data tabular-nums text-text-main lg:whitespace-nowrap">{formatearFechaHora(partido.inicio)}</span>
      </td>
      <td className={CLASE_CELDA}>
        <Rotulo>Marcador</Rotulo>
        <span className="flex flex-wrap items-center gap-2">
          <span className="whitespace-nowrap font-mono text-headline-sm tabular-nums text-text-main">
            {marcador.golesLocal ?? '—'} – {marcador.golesVisitante ?? '—'}
          </span>
          {conPenales && (
            <span className="whitespace-nowrap text-body-sm text-text-muted">
              Penales <span className="font-mono tabular-nums">{marcador.penalesLocal} – {marcador.penalesVisitante}</span>
            </span>
          )}
          {marcador.porDefault && <Insignia variante="advertencia">Por default</Insignia>}
        </span>
      </td>
      <td className={CLASE_CELDA}>
        <Rotulo>Capturista</Rotulo>
        <span className="break-words text-body-md text-text-main">{fila.capturista?.nombre ?? '—'}</span>
      </td>
      <td className={CLASE_CELDA}>
        <Rotulo>Plazo</Rotulo>
        {plazo && fila.plazoVenceEn ? (
          <span title={formatearFechaHora(fila.plazoVenceEn)} className="w-fit">
            <Insignia variante={plazo.vencido ? 'error' : 'advertencia'} icono={plazo.vencido ? TimerOff : Hourglass}>
              {plazo.texto}
            </Insignia>
          </span>
        ) : (
          <span className="text-body-md text-text-muted">—</span>
        )}
      </td>
      <td className="col-span-2 flex lg:table-cell lg:px-4 lg:py-3 lg:text-right lg:align-top">
        {fila.acciones.includes('APROBAR_VENCIDA') ? (
          <Button
            icono={CheckCircle2}
            aria-label={`Aprobar la cédula de ${nombre}`}
            className="w-full lg:w-auto"
            onClick={() => onAprobar(fila)}
          >
            Aprobar
          </Button>
        ) : fila.acciones.includes('APROBAR') || fila.acciones.includes('DEVOLVER') ? (
          <Link
            to={destino}
            aria-label={`Validar la cédula de ${nombre}`}
            className={`${clasesBoton('primario')} w-full lg:w-auto`}
          >
            Validar
            <ArrowRight aria-hidden="true" className="size-4 shrink-0" />
          </Link>
        ) : (
          <Link
            to={destino}
            aria-label={`Ver cédula de ${nombre}`}
            className={`${clasesBoton('secundario')} w-full lg:w-auto`}
          >
            <Eye aria-hidden="true" className="size-4 shrink-0" />
            Ver cédula
          </Link>
        )}
      </td>
    </tr>
  )
}
