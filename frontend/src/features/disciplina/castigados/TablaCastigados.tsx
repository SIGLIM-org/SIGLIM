import { Link } from 'react-router'
import { EyeOff, Globe } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { Insignia } from '@/components/ui/Insignia'
import { etiquetaSujeto, etiquetaTipoSancion } from '@/features/disciplina/etiquetas'
import { cantidad, estadoSancion, sancionado, vigencia } from '@/features/disciplina/expedientes/formatoSancion'
import type { Sancion } from '@/features/disciplina/expedientes/tipos'
import { formatearFechaHora } from '@/features/temporadas/fechas'

const CLASE_ENCABEZADO = 'px-4 py-3 text-left text-label-sm uppercase tracking-wide text-text-muted'
const CLASE_CELDA = 'flex min-w-0 flex-col gap-1 xl:table-cell xl:px-4 xl:py-3 xl:align-top'

/** Rótulo de la celda en la tarjeta del celular; en la tabla lo da el encabezado. */
function Rotulo({ children }: { children: string }) {
  return (
    <span aria-hidden="true" className="text-label-sm uppercase tracking-wide text-text-muted xl:hidden">
      {children}
    </span>
  )
}

/** «N de M partidos» con su barra; solo las suspensiones por partidos tienen cumplimiento. */
function Cumplimiento({ sancion }: { sancion: Sancion }) {
  if (sancion.partidos === null) {
    return <span className="text-body-md text-text-muted">—</span>
  }
  const texto = cantidad(sancion) ?? ''
  const avance = Math.min(100, Math.round((sancion.partidosCumplidos / Math.max(1, sancion.partidos)) * 100))
  return (
    <>
      <span className="block font-mono text-mono-data tabular-nums text-text-main">{texto}</span>
      <span
        role="progressbar"
        aria-label="Partidos cumplidos"
        aria-valuemin={0}
        aria-valuemax={sancion.partidos}
        aria-valuenow={Math.min(sancion.partidosCumplidos, sancion.partidos)}
        aria-valuetext={texto}
        className="mt-1 block h-1.5 w-full max-w-40 overflow-hidden rounded-full bg-border"
      >
        <span className="block h-full rounded-full bg-primary" style={{ width: `${avance}%` }} />
      </span>
    </>
  )
}

function Publicacion({ sancion }: { sancion: Sancion }) {
  if (sancion.publicadaEn) {
    return (
      <>
        <span className="block w-fit">
          <Insignia variante="exito" icono={Globe}>Publicada</Insignia>
        </span>
        <span className="block text-body-sm text-text-muted">{formatearFechaHora(sancion.publicadaEn)}</span>
      </>
    )
  }
  if (sancion.estado === 'VIGENTE') {
    return (
      <span className="block w-fit">
        <Insignia variante="neutra" icono={EyeOff}>Sin publicar</Insignia>
      </span>
    )
  }
  return <span className="text-body-md text-text-muted">—</span>
}

type Props = {
  sanciones: Sancion[]
  descripcion: string
  onPublicar: (sancion: Sancion) => void
}

/**
 * Lista de castigados (B-20.2, UI-016, RF-066): tabla en escritorio y tarjetas en celular, con el contexto,
 * el cumplimiento, el artículo y la publicación de cada sanción. «Publicar» aparece solo si la sanción trae
 * la acción `PUBLICAR` (RF-068, DEC-288); es un botón y no un interruptor porque no se puede retirar.
 */
export function TablaCastigados({ sanciones, descripcion, onPublicar }: Props) {
  return (
    <div className="overflow-hidden rounded-lg border border-border bg-surface">
      <table className="block w-full xl:table">
        <caption className="sr-only">{descripcion}</caption>
        <thead className="hidden border-b border-border bg-background xl:table-header-group">
          <tr>
            {['Sancionado', 'Sanción', 'Cumplimiento', 'Vigencia', 'Artículo', 'Publicación'].map((titulo) => (
              <th key={titulo} scope="col" className={CLASE_ENCABEZADO}>
                {titulo}
              </th>
            ))}
            <th scope="col" className={`${CLASE_ENCABEZADO} text-right`}>
              Acción
            </th>
          </tr>
        </thead>
        <tbody className="block xl:table-row-group">
          {sanciones.map((sancion) => {
            const nombre = sancionado(sancion)
            const { equipo, club } = sancion.contexto
            const pertenencia = [equipo?.nombre, club?.nombre].filter(Boolean).join(' · ')
            const estado = estadoSancion[sancion.estado]
            const { partidos } = sancion
            const valor = partidos === null ? cantidad(sancion) : `${partidos} ${partidos === 1 ? 'partido' : 'partidos'}`
            return (
              <tr
                key={sancion.id}
                className="grid grid-cols-1 gap-3 border-b border-border p-4 last:border-b-0 sm:grid-cols-2 xl:table-row xl:p-0"
              >
                <th scope="row" className="text-left font-normal sm:col-span-2 xl:table-cell xl:min-w-52 xl:px-4 xl:py-3 xl:align-top">
                  <span className="block break-words text-body-md font-semibold text-text-main">{nombre}</span>
                  <span className="block text-body-sm text-text-muted">
                    {etiquetaSujeto[sancion.sujeto]}
                    {pertenencia && ` · ${pertenencia}`}
                  </span>
                  <Link
                    to={`/app/disciplina/expedientes/${encodeURIComponent(sancion.expediente.id)}`}
                    aria-label={`Ver el expediente ${sancion.expediente.folio}`}
                    className="font-mono text-body-sm tabular-nums text-primary underline-offset-2 hover:underline"
                  >
                    {sancion.expediente.folio}
                  </Link>
                </th>
                <td className={CLASE_CELDA}>
                  <Rotulo>Sanción</Rotulo>
                  <span className="block text-body-md text-text-main">{etiquetaTipoSancion[sancion.tipo]}</span>
                  {valor && <span className="block font-mono text-mono-data tabular-nums text-text-main">{valor}</span>}
                </td>
                <td className={CLASE_CELDA}>
                  <Rotulo>Cumplimiento</Rotulo>
                  <Cumplimiento sancion={sancion} />
                </td>
                <td className={CLASE_CELDA}>
                  <Rotulo>Vigencia</Rotulo>
                  <span className="block text-body-md text-text-main">{vigencia(sancion)}</span>
                  <span className="block w-fit">
                    <Insignia variante={estado.variante}>{estado.texto}</Insignia>
                  </span>
                </td>
                <td className={CLASE_CELDA}>
                  <Rotulo>Artículo</Rotulo>
                  {sancion.articulo ? (
                    <>
                      <span className="block text-body-md font-medium text-text-main">Art. {sancion.articulo.numero}</span>
                      <span title={sancion.articulo.descripcion} className="line-clamp-2 max-w-56 text-body-sm text-text-muted">
                        {sancion.articulo.descripcion}
                      </span>
                    </>
                  ) : (
                    <span className="text-body-md text-text-muted">—</span>
                  )}
                </td>
                <td className={CLASE_CELDA}>
                  <Rotulo>Publicación</Rotulo>
                  <Publicacion sancion={sancion} />
                </td>
                <td className="flex sm:col-span-2 xl:table-cell xl:px-4 xl:py-3 xl:text-right xl:align-top">
                  {sancion.acciones.includes('PUBLICAR') && (
                    <Button variante="secundario" icono={Globe} onClick={() => onPublicar(sancion)}
                      aria-label={`Publicar la sanción de ${nombre} (${sancion.expediente.folio})`}>
                      Publicar
                    </Button>
                  )}
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
