import { Ban, Calculator, CircleDashed, Lock, ReceiptText, type LucideIcon } from 'lucide-react'
import { InsigniaNoOficial } from '@/components/ui/InsigniaNoOficial'
import type { TonoEfecto, VistaPreviaSancion } from '@/features/disciplina/expedientes/efectos'
import type { Articulo } from '@/features/disciplina/tipos'

type Props = {
  sinSancion: boolean
  articulo: Articulo | null
  sanciones: VistaPreviaSancion[]
  /** Para el modal de confirmación: sin título propio. */
  compacta?: boolean
}

const tonos: Record<TonoEfecto, { icono: LucideIcon; clase: string; texto: string }> = {
  bloqueo: { icono: Ban, clase: 'text-error-strong', texto: 'Bloquea' },
  calculo: { icono: Calculator, clase: 'text-info-strong', texto: 'Cambia la tabla' },
  cobro: { icono: ReceiptText, clase: 'text-warning-strong', texto: 'Genera un cobro' },
  pendiente: { icono: CircleDashed, clase: 'text-text-muted', texto: 'Sin efecto automático' },
}

/**
 * Vista previa de lo que pasará al emitir la resolución (H-27.3, «Terminado cuando: vista previa de
 * efectos»; RF-063, RF-064, RF-065): a quién se sanciona, con qué, desde cuándo y qué bloquea o cambia.
 * Solo afirma efectos que el sistema aplica hoy; lo demás se rotula «Sin efecto automático».
 */
export function VistaPreviaEfectos({ sinSancion, articulo, sanciones, compacta = false }: Props) {
  const Encabezado = compacta ? 'h3' : 'h2'

  return (
    <div className="flex flex-col gap-4">
      {!compacta && (
        <Encabezado id="titulo-vista-previa" className="text-headline-md text-text-main">
          Vista previa de efectos
        </Encabezado>
      )}

      {sinSancion ? (
        <p className="text-body-md text-text-main">Se resuelve sin sanción: nadie queda sancionado.</p>
      ) : !articulo ? (
        <p className="text-body-md text-text-muted">Elige un artículo para ver qué pasará.</p>
      ) : (
        <>
          <p className="flex flex-wrap items-center gap-2 text-body-md text-text-main">
            <span>
              Con el <span className="font-mono tabular-nums">Art. {articulo.numero}</span>
            </span>
            {articulo.esDemo && <InsigniaNoOficial />}
          </p>
          {sanciones.length === 0 ? (
            <p className="text-body-md text-text-muted">Agrega a quién se sanciona.</p>
          ) : (
            <ol className="flex flex-col gap-3">
              {sanciones.map((sancion, indice) => (
                <li key={indice} className="flex flex-col gap-2 rounded-md border border-border bg-surface p-3">
                  <p className="flex flex-col">
                    <span
                      className={`break-words text-body-md font-semibold ${sancion.sancionado === 'Sin elegir' ? 'text-text-muted' : 'text-text-main'}`}
                    >
                      {sancion.sancionado}
                    </span>
                    <span className="text-body-md text-text-main">{sancion.sancion}</span>
                    <span className="text-body-sm text-text-muted">{sancion.vigencia}</span>
                  </p>
                  {sancion.efectos.length > 0 && (
                    <ul className="flex flex-col gap-1.5">
                      {sancion.efectos.map((efecto) => {
                        const tono = tonos[efecto.tono]
                        return (
                          <li key={efecto.texto} className={`flex items-start gap-2 text-body-sm ${tono.clase}`}>
                            <tono.icono aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
                            <span>
                              <span className="sr-only">{tono.texto}: </span>
                              {efecto.texto}
                            </span>
                          </li>
                        )
                      })}
                    </ul>
                  )}
                </li>
              ))}
            </ol>
          )}
        </>
      )}

      <p className="flex items-start gap-2 text-body-sm text-text-main">
        <Lock aria-hidden="true" className="mt-0.5 size-4 shrink-0 text-text-muted" />
        El expediente pasará a «Resuelto» y la resolución no se podrá modificar.
      </p>
    </div>
  )
}
