import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { ArrowRight, Eye, Shield, User } from 'lucide-react'
import { clasesBoton } from '@/components/ui/estilosBoton'
import { Insignia } from '@/components/ui/Insignia'
import {
  estadoExpediente,
  nombreInvolucrado,
  nombrePartido,
  origenExpediente,
  textoMinuto,
} from '@/features/disciplina/expedientes/etiquetas'
import type { ExpedienteResumen } from '@/features/disciplina/expedientes/tipos'
import { formatearFechaHora } from '@/features/temporadas/fechas'

type Props = {
  fila: ExpedienteResumen
  /** `Date.now()` de la página, para que todas las filas calculen la antigüedad con el mismo instante. */
  ahora: number
}

const CLASE_CELDA = 'flex min-w-0 flex-col gap-0.5 lg:table-cell lg:px-4 lg:py-3 lg:align-top'
const DIA = 24 * 60 * 60 * 1000

/** Rótulo de la celda en la tarjeta del celular; en la tabla de escritorio lo da el encabezado. */
function Rotulo({ children }: { children: ReactNode }) {
  return (
    <span aria-hidden="true" className="text-label-sm uppercase tracking-wide text-text-muted lg:hidden">
      {children}
    </span>
  )
}

/** «Hoy», «1 día», «12 días»: indicador calculado, no un plazo reglamentario (D-07). */
function antiguedad(abiertoEn: string, ahora: number): string {
  const dias = Math.max(0, Math.floor((ahora - Date.parse(abiertoEn)) / DIA))
  return dias === 0 ? 'Hoy' : `${dias} ${dias === 1 ? 'día' : 'días'}`
}

/**
 * Un expediente de la bandeja F-30 (H-27.3): folio, origen, partido e incidencia, involucrados,
 * antigüedad y el estado. En escritorio es una fila de tabla y en el celular, una tarjeta.
 */
export function FilaExpediente({ fila, ahora }: Props) {
  const estado = estadoExpediente[fila.estado]
  const destino = `/app/disciplina/expedientes/${encodeURIComponent(fila.id)}`
  const porAtender = fila.estado === 'ABIERTO' || fila.estado === 'EN_REVISION'
  const minuto = fila.incidencia ? textoMinuto(fila.incidencia.minuto) : null

  return (
    <tr className="grid grid-cols-2 gap-x-4 gap-y-3 border-b border-border p-4 last:border-b-0 lg:table-row lg:p-0">
      <th scope="row" className="col-span-2 text-left font-normal lg:table-cell lg:px-4 lg:py-3 lg:align-top">
        <div className="flex flex-col gap-1">
          <span className="font-mono text-mono-data font-semibold tabular-nums text-text-main">{fila.folio}</span>
          <span className="flex flex-wrap items-center gap-2 text-body-sm text-text-muted">
            <span className="font-mono tabular-nums">{formatearFechaHora(fila.abiertoEn)}</span>
            <span aria-hidden="true">·</span>
            {origenExpediente[fila.origen]}
          </span>
        </div>
      </th>
      <td className={`${CLASE_CELDA} col-span-2 lg:col-span-1`}>
        <Rotulo>Partido e incidencia</Rotulo>
        {fila.partido ? (
          <span className="block break-words text-body-md font-semibold text-text-main">{nombrePartido(fila.partido)}</span>
        ) : (
          <span className="block text-body-md text-text-muted">Sin partido de origen</span>
        )}
        {fila.incidencia && (
          <span className="block break-words text-body-sm text-text-muted">
            {fila.incidencia.tipo.nombre}
            {minuto && <span className="font-mono tabular-nums"> · {minuto}</span>}
          </span>
        )}
      </td>
      <td className={`${CLASE_CELDA} col-span-2 lg:col-span-1`}>
        <Rotulo>Involucrados</Rotulo>
        {fila.involucrados.length === 0 ? (
          <span className="text-body-md text-text-muted">—</span>
        ) : (
          <ul className="flex flex-col gap-1">
            {fila.involucrados.map((involucrado) => {
              const Icono = involucrado.personaId ? User : Shield
              return (
                <li
                  key={involucrado.personaId ?? involucrado.equipoId}
                  className="flex items-start gap-1.5 break-words text-body-md text-text-main"
                >
                  <Icono aria-hidden="true" className="mt-0.5 size-3.5 shrink-0 text-text-muted" />
                  <span className={involucrado.nombre ? undefined : 'text-text-muted'}>
                    {nombreInvolucrado(involucrado)}
                  </span>
                </li>
              )
            })}
          </ul>
        )}
      </td>
      <td className={CLASE_CELDA}>
        <Rotulo>Antigüedad</Rotulo>
        <span className="font-mono text-mono-data tabular-nums text-text-main lg:whitespace-nowrap">
          {antiguedad(fila.abiertoEn, ahora)}
        </span>
      </td>
      <td className={CLASE_CELDA}>
        <Rotulo>Estado</Rotulo>
        <span className="w-fit">
          <Insignia variante={estado.variante} icono={estado.icono}>
            {estado.texto}
          </Insignia>
        </span>
      </td>
      <td className="col-span-2 flex lg:table-cell lg:px-4 lg:py-3 lg:text-right lg:align-top">
        <Link
          to={destino}
          aria-label={`${porAtender ? 'Revisar' : 'Ver'} el expediente ${fila.folio}`}
          className={`${clasesBoton(porAtender ? 'primario' : 'secundario')} w-full lg:w-auto`}
        >
          {porAtender ? (
            <>
              Revisar
              <ArrowRight aria-hidden="true" className="size-4 shrink-0" />
            </>
          ) : (
            <>
              <Eye aria-hidden="true" className="size-4 shrink-0" />
              Ver
            </>
          )}
        </Link>
      </td>
    </tr>
  )
}
