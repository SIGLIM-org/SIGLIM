import { useId, useState } from 'react'
import { Scale } from 'lucide-react'
import { etiquetaCriterio } from '@/features/temporadas/etiquetas'
import type { CriterioDesempate } from '@/features/temporadas/tipos'

type Props = {
  criterio: CriterioDesempate
  equipo: string
}

/**
 * Criterio que definió el empate de un equipo, con su explicación en un tooltip (F-29, H-18.2, RF-050,
 * DEC-270). El tooltip se abre al pasar el puntero o al enfocar con el teclado y se cierra con Esc; su
 * texto también está en `aria-describedby`, así que un lector de pantalla lo anuncia sin abrirlo.
 */
export function InsigniaCriterio({ criterio, equipo }: Props) {
  const id = useId()
  const [abierto, setAbierto] = useState(false)
  const { texto, descripcion } = etiquetaCriterio[criterio]

  return (
    <span
      className="relative inline-flex"
      onMouseEnter={() => setAbierto(true)}
      onMouseLeave={() => setAbierto(false)}
    >
      <button
        type="button"
        aria-describedby={`${id}-tooltip`}
        aria-label={`${equipo}: desempate por ${texto.toLowerCase()}`}
        onFocus={() => setAbierto(true)}
        onBlur={() => setAbierto(false)}
        onKeyDown={(evento) => {
          if (evento.key === 'Escape') {
            setAbierto(false)
          }
        }}
        className="inline-flex min-h-6 items-center gap-1 rounded-sm bg-info/12 px-1.5 text-label-sm text-info-strong uppercase outline-offset-2 transition-colors hover:bg-info/20"
      >
        <Scale aria-hidden="true" className="size-3.5 shrink-0" />
        {texto}
      </button>
      <span
        id={`${id}-tooltip`}
        role="tooltip"
        hidden={!abierto}
        className="absolute top-full left-0 z-20 mt-1.5 w-64 rounded-md border border-border bg-surface-dark px-3 py-2 text-body-sm text-on-surface-dark shadow-overlay"
      >
        Desempate definido por <strong className="font-semibold">{texto.toLowerCase()}</strong>: {descripcion} Fue el
        primer criterio, en el orden configurado, que separó a este equipo de los que tenían sus mismos puntos.
      </span>
    </span>
  )
}
