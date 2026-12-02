import { etiquetaSujeto, etiquetaTipoSancion } from '@/features/disciplina/etiquetas'
import { textoPartidosSuspension, textoVigencia } from '@/features/portal/formato'
import type { SancionPublica } from '@/features/portal/tipos'

type Props = {
  /** Sanciones tal como las devuelve el backend: sin CURP, folio, expediente ni monto (RNF-012). */
  sanciones: SancionPublica[]
}

/** «3 partidos (1 cumplido)», solo en una suspensión por partidos. */
function partidosDe({ tipo, partidos, partidosCumplidos }: SancionPublica): string | undefined {
  return tipo === 'SUSPENSION_PARTIDOS' && partidos !== null
    ? textoPartidosSuspension(partidos, partidosCumplidos)
    : undefined
}

/** El sujeto («Equipo», «Club»…) se omite si el nombre ya lo dice, como «Jugador (dato reservado)». */
function sujetoDe({ sujeto, sancionado }: SancionPublica): string | undefined {
  const etiqueta = etiquetaSujeto[sujeto]

  return sancionado.startsWith(etiqueta) ? undefined : etiqueta
}

/** Equipo de la sanción; en una sanción a un club no hay equipo ni categoría. */
function equipoDe({ equipo, sujeto }: SancionPublica): string {
  return equipo?.nombre ?? (sujeto === 'CLUB' ? 'Club' : '—')
}

function Articulo({ articulo }: Pick<SancionPublica, 'articulo'>) {
  if (!articulo) {
    return (
      <span className="text-text-muted">
        <span aria-hidden="true">—</span>
        <span className="sr-only">Sin artículo</span>
      </span>
    )
  }

  return (
    <>
      <span className="font-medium text-text-main">Art. {articulo.numero}</span>
      <span className="text-text-muted"> · {articulo.descripcion}</span>
    </>
  )
}

function Sancionado({ sancion }: { sancion: SancionPublica }) {
  const sujeto = sujetoDe(sancion)

  return (
    <span className="flex flex-col">
      <span className="break-words font-medium text-text-main">{sancion.sancionado}</span>
      {sujeto && <span className="text-body-sm text-text-muted">{sujeto}</span>}
    </span>
  )
}

/**
 * Sanciones vigentes publicadas [PROPUESTA] (DEC-283): tabla en `lg` y tarjetas en pantallas
 * pequeñas. Muestra el tipo, el sancionado tal como llega (incluido «Jugador (dato reservado)»), el
 * equipo y la categoría (en una sanción a un club, «Club»), los partidos y los cumplidos solo en una
 * suspensión, la vigencia y el artículo. Nunca CURP, folio ni monto: el contrato no los trae.
 *
 * Refs: B-26.2, B-10, UI-020, RF-087, RF-145, RNF-012, DEC-278, DEC-283
 */
export function ListaSanciones({ sanciones }: Props) {
  return (
    <>
      <div className="hidden overflow-hidden rounded-lg border border-border bg-surface lg:block">
        <table className="w-full text-left text-body-md">
          <caption className="sr-only">Sanciones vigentes publicadas</caption>
          <thead className="border-b-2 border-border bg-background">
            <tr className="text-label-sm uppercase text-text-muted">
              <th scope="col" className="px-4 py-3">Sanción</th>
              <th scope="col" className="px-4 py-3">Sancionado</th>
              <th scope="col" className="px-4 py-3">Equipo y categoría</th>
              <th scope="col" className="px-4 py-3">Vigencia</th>
              <th scope="col" className="px-4 py-3">Artículo</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-border">
            {sanciones.map((sancion) => {
              const partidos = partidosDe(sancion)

              return (
                <tr key={sancion.id} className="align-top">
                  <td className="px-4 py-3">
                    <span className="block font-medium text-text-main">
                      {etiquetaTipoSancion[sancion.tipo]}
                    </span>
                    {partidos && <span className="text-body-sm text-text-muted">{partidos}</span>}
                  </td>
                  <td className="px-4 py-3">
                    <Sancionado sancion={sancion} />
                  </td>
                  <td className="px-4 py-3">
                    <span className="block text-text-main">{equipoDe(sancion)}</span>
                    {sancion.categoria && (
                      <span className="text-body-sm text-text-muted">{sancion.categoria.nombre}</span>
                    )}
                  </td>
                  <td className="px-4 py-3 text-text-main">
                    {textoVigencia(sancion.vigenteDesde, sancion.vigenteHasta)}
                  </td>
                  <td className="px-4 py-3">
                    <Articulo articulo={sancion.articulo} />
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>

      <ul aria-label="Sanciones vigentes publicadas" className="flex flex-col gap-3 lg:hidden">
        {sanciones.map((sancion) => {
          const partidos = partidosDe(sancion)

          return (
            <li
              key={sancion.id}
              className="flex flex-col gap-3 rounded-lg border border-border bg-surface p-4"
            >
              <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
                <p className="text-headline-sm text-text-main">
                  {etiquetaTipoSancion[sancion.tipo]}
                </p>
                {partidos && <p className="text-body-md text-text-muted">{partidos}</p>}
              </div>
              <Sancionado sancion={sancion} />
              <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1.5 text-body-md">
                <dt className="text-text-muted">Equipo</dt>
                <dd className="min-w-0 break-words text-text-main">
                  {equipoDe(sancion)}
                  {sancion.categoria && (
                    <span className="text-text-muted"> · {sancion.categoria.nombre}</span>
                  )}
                </dd>
                <dt className="text-text-muted">Vigencia</dt>
                <dd className="text-text-main">
                  {textoVigencia(sancion.vigenteDesde, sancion.vigenteHasta)}
                </dd>
                <dt className="text-text-muted">Artículo</dt>
                <dd className="min-w-0 break-words">
                  <Articulo articulo={sancion.articulo} />
                </dd>
              </dl>
            </li>
          )
        })}
      </ul>
    </>
  )
}
