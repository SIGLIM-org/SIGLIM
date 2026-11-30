import { Trash2 } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { CampoTexto } from '@/components/ui/CampoTexto'
import { etiquetaSujeto } from '@/features/disciplina/etiquetas'
import {
  idDeInvolucrado,
  type BorradorSancion,
} from '@/features/disciplina/expedientes/efectos'
import { nombreInvolucrado } from '@/features/disciplina/expedientes/etiquetas'
import type { Involucrado } from '@/features/disciplina/expedientes/tipos'
import type { Articulo } from '@/features/disciplina/tipos'
import type { ErroresFormulario } from '@/features/disciplina/expedientes/formulario'

type Props = {
  indice: number
  articulo: Articulo
  borrador: BorradorSancion
  /** Involucrados que el artículo puede sancionar (RF-058). */
  opciones: Involucrado[]
  errores: ErroresFormulario
  /** Se puede quitar cuando hay más de una sanción. */
  removible: boolean
  onCambiar: (borrador: BorradorSancion) => void
  onQuitar: () => void
}

/**
 * Una sanción del artículo elegido (RF-062, RF-063): a quién, la cantidad que su tipo usa (prellenada
 * con la del artículo) y la vigencia. La suspensión es por partidos y no lleva fecha de fin.
 */
export function EditorSancion({ indice, articulo, borrador, opciones, errores, removible, onCambiar, onQuitar }: Props) {
  const campo = `sanciones[${indice}]`
  const prefijo = `sancion-${indice}`
  const cambiar = (cambios: Partial<BorradorSancion>) => onCambiar({ ...borrador, ...cambios })
  const porPartidos = articulo.tipoSancion === 'SUSPENSION_PARTIDOS'

  return (
    <fieldset className="flex min-w-0 flex-col gap-4 rounded-md border border-border p-4">
      <legend className="px-1 text-label-md text-text-main">Sanción {indice + 1}</legend>

      <CampoSeleccion
        id={`${prefijo}-sujeto`}
        etiqueta={etiquetaSujeto[articulo.sujeto] + ' sancionado'}
        required
        value={borrador.sujetoId}
        onChange={(evento) => cambiar({ sujetoId: evento.target.value })}
        error={errores[campo]}
      >
        <option value="">Elige entre los involucrados</option>
        {opciones.map((opcion) => (
          <option key={idDeInvolucrado(opcion)} value={idDeInvolucrado(opcion)}>
            {nombreInvolucrado(opcion)}
          </option>
        ))}
      </CampoSeleccion>

      <div className="grid gap-4 sm:grid-cols-2">
        {porPartidos && (
          <CampoTexto
            id={`${prefijo}-partidos`}
            etiqueta="Partidos de suspensión"
            required
            inputMode="numeric"
            value={borrador.partidos}
            onChange={(evento) => cambiar({ partidos: evento.target.value })}
            ayuda={articulo.partidosSuspension === null ? undefined : 'Prellenado con el valor del artículo.'}
            error={errores[`${campo}.partidos`]}
          />
        )}
        {articulo.tipoSancion === 'PERDIDA_PUNTOS' && (
          <CampoTexto
            id={`${prefijo}-puntos`}
            etiqueta="Puntos que se pierden"
            required
            inputMode="numeric"
            value={borrador.puntos}
            onChange={(evento) => cambiar({ puntos: evento.target.value })}
            ayuda={articulo.puntos === null ? undefined : 'Prellenado con el valor del artículo.'}
            error={errores[`${campo}.puntos`]}
          />
        )}
        {articulo.tipoSancion === 'MULTA' && (
          <CampoTexto
            id={`${prefijo}-monto`}
            etiqueta="Monto de la multa (MXN)"
            required
            inputMode="decimal"
            value={borrador.monto}
            onChange={(evento) => cambiar({ monto: evento.target.value })}
            ayuda={articulo.montoMulta === null ? undefined : 'Prellenado con el valor del artículo.'}
            error={errores[`${campo}.monto`]}
          />
        )}
        <CampoTexto
          id={`${prefijo}-desde`}
          etiqueta="Vigente desde"
          type="date"
          required
          value={borrador.vigenteDesde}
          onChange={(evento) => cambiar({ vigenteDesde: evento.target.value })}
          error={errores[`${campo}.vigenteDesde`]}
        />
        {!porPartidos && (
          <CampoTexto
            id={`${prefijo}-hasta`}
            etiqueta="Vigente hasta"
            type="date"
            min={borrador.vigenteDesde || undefined}
            value={borrador.vigenteHasta}
            onChange={(evento) => cambiar({ vigenteHasta: evento.target.value })}
            ayuda="Déjalo vacío si no tiene fecha de fin."
            error={errores[`${campo}.vigenteHasta`]}
          />
        )}
      </div>

      {removible && (
        <Button variante="secundario" icono={Trash2} onClick={onQuitar} className="w-full sm:w-fit">
          Quitar sanción {indice + 1}
        </Button>
      )}
    </fieldset>
  )
}
