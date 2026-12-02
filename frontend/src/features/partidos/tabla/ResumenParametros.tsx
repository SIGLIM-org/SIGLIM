import { ListOrdered } from 'lucide-react'
import { Insignia } from '@/components/ui/Insignia'
import { InsigniaNoOficial } from '@/components/ui/InsigniaNoOficial'
import type { ParametrosTabla } from '@/features/partidos/tabla/tipos'

type Props = {
  temporada: string
  parametros: ParametrosTabla | null
}

/**
 * Temporada y parámetros con los que se calculó una tabla (F-29, RF-049, DEC-72). Los valores de
 * demostración se rotulan «No oficial» tanto en la tabla vigente como en la foto guardada.
 */
export function ResumenParametros({ temporada, parametros }: Props) {
  return (
    <div className="flex flex-wrap items-center gap-2 text-body-sm text-text-muted">
      <span>{temporada}</span>
      {parametros && (
        <>
          <span aria-hidden="true">·</span>
          <Insignia variante="neutra" icono={ListOrdered}>
            Parámetros versión {parametros.version}
          </Insignia>
          {parametros.esDemo && <InsigniaNoOficial />}
          <span className="font-mono tabular-nums">
            Victoria {parametros.puntosVictoria} · Empate {parametros.puntosEmpate} · Derrota {parametros.puntosDerrota}
          </span>
        </>
      )}
    </div>
  )
}
