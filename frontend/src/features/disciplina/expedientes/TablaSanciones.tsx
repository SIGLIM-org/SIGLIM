import { Insignia, type VarianteInsignia } from '@/components/ui/Insignia'
import { etiquetaEfecto, etiquetaTipoSancion } from '@/features/disciplina/etiquetas'
import type { EstadoSancion, Sancion } from '@/features/disciplina/expedientes/tipos'
import { formatearFecha } from '@/features/temporadas/fechas'

const formatoMoneda = new Intl.NumberFormat('es-MX', { style: 'currency', currency: 'MXN' })
const CLASE_ENCABEZADO = 'px-3 py-2 text-left text-label-sm uppercase tracking-wide text-text-muted'
const CLASE_CELDA = 'flex min-w-0 flex-col gap-0.5 sm:table-cell sm:px-3 sm:py-2 sm:align-top'

/** Rótulo de la celda en la tarjeta del celular; en la tabla lo da el encabezado. */
function Rotulo({ children }: { children: string }) {
  return (
    <span aria-hidden="true" className="text-label-sm uppercase tracking-wide text-text-muted sm:hidden">
      {children}
    </span>
  )
}

const estadoSancion: Record<EstadoSancion, { texto: string; variante: VarianteInsignia }> = {
  VIGENTE: { texto: 'Vigente', variante: 'error' },
  CUMPLIDA: { texto: 'Cumplida', variante: 'exito' },
  REVOCADA: { texto: 'Revocada', variante: 'neutra' },
}

function sancionado(sancion: Sancion): string {
  const referencia = sancion.persona ?? sancion.equipo ?? sancion.club
  return referencia?.nombre ?? 'Persona sin acceso a sus datos'
}

function cantidad(sancion: Sancion): string | null {
  if (sancion.partidos !== null) {
    return `${sancion.partidosCumplidos} de ${sancion.partidos} ${sancion.partidos === 1 ? 'partido' : 'partidos'}`
  }
  if (sancion.puntos !== null) {
    return `${sancion.puntos} ${sancion.puntos === 1 ? 'punto' : 'puntos'}`
  }
  return sancion.monto !== null ? formatoMoneda.format(sancion.monto) : null
}

function vigencia(sancion: Sancion): string {
  const desde = formatearFecha(sancion.vigenteDesde)
  if (sancion.partidos !== null) {
    return `Desde ${desde}, por partidos`
  }
  return sancion.vigenteHasta ? `${desde} – ${formatearFecha(sancion.vigenteHasta)}` : `Desde ${desde}`
}

/**
 * Sanciones de una resolución con su vigencia calculada por el backend (RF-063) y su estado. Son de solo
 * lectura: una resolución no se modifica (RF-065).
 */
export function TablaSanciones({ sanciones }: { sanciones: Sancion[] }) {
  return (
    <div className="overflow-hidden rounded-md border border-border">
      <table className="block w-full sm:table">
        <caption className="sr-only">Sanciones de la resolución</caption>
        <thead className="hidden border-b border-border bg-background sm:table-header-group">
          <tr>
            <th scope="col" className={CLASE_ENCABEZADO}>
              Sancionado
            </th>
            <th scope="col" className={CLASE_ENCABEZADO}>
              Sanción
            </th>
            <th scope="col" className={CLASE_ENCABEZADO}>
              Vigencia
            </th>
            <th scope="col" className={CLASE_ENCABEZADO}>
              Estado
            </th>
          </tr>
        </thead>
        <tbody className="block sm:table-row-group">
          {sanciones.map((sancion) => {
            const estado = estadoSancion[sancion.estado]
            const valor = cantidad(sancion)
            return (
              <tr
                key={sancion.id}
                className="grid grid-cols-2 gap-x-3 gap-y-2 border-b border-border p-3 last:border-b-0 sm:table-row sm:p-0"
              >
                <th scope="row" className="col-span-2 text-left font-normal sm:table-cell sm:px-3 sm:py-2 sm:align-top">
                  <span className="break-words text-body-md font-semibold text-text-main">{sancionado(sancion)}</span>
                </th>
                <td className={CLASE_CELDA}>
                  <Rotulo>Sanción</Rotulo>
                  <span className="block text-body-md text-text-main">{etiquetaTipoSancion[sancion.tipo]}</span>
                  {valor && <span className="block font-mono text-mono-data tabular-nums text-text-main">{valor}</span>}
                  {sancion.efecto === 'RETROACTIVO' && (
                    <span className="block text-body-sm text-text-muted">{etiquetaEfecto[sancion.efecto]}</span>
                  )}
                </td>
                <td className={CLASE_CELDA}>
                  <Rotulo>Vigencia</Rotulo>
                  <span className="text-body-md text-text-main">{vigencia(sancion)}</span>
                </td>
                <td className={`${CLASE_CELDA} col-span-2 sm:col-span-1`}>
                  <span className="w-fit">
                    <Insignia variante={estado.variante}>{estado.texto}</Insignia>
                  </span>
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
