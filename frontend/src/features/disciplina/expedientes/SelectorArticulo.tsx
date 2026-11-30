import { InsigniaNoOficial } from '@/components/ui/InsigniaNoOficial'
import { etiquetaEfecto, etiquetaSujeto, etiquetaTipoSancion, valorSancion } from '@/features/disciplina/etiquetas'
import type { Articulo } from '@/features/disciplina/tipos'

type Props = {
  articulos: Articulo[]
  seleccionado: string | null
  /** Motivo por el que un artículo no se puede elegir (no hay a quién sancionar), por `id`. */
  bloqueados: Record<string, string>
  onSeleccionar: (articulo: Articulo) => void
  error?: string
  deshabilitado?: boolean
}

/**
 * Artículos activos del catálogo de la liga para fundar la resolución (RF-060, D-07): solo los del
 * catálogo, nunca uno escrito a mano. Los `[DEMO]` se rotulan «No oficial».
 */
export function SelectorArticulo({ articulos, seleccionado, bloqueados, onSeleccionar, error, deshabilitado }: Props) {
  return (
    <fieldset
      aria-describedby={error ? 'articulo-error' : undefined}
      aria-invalid={error ? true : undefined}
      disabled={deshabilitado}
      className="flex min-w-0 flex-col gap-2 disabled:opacity-60"
    >
      <legend className="mb-2 text-headline-sm text-text-main">
        Artículo del reglamento
        <span aria-hidden="true" className="ml-0.5 text-error">
          *
        </span>
      </legend>
      {error && (
        <p id="articulo-error" role="alert" className="text-body-sm text-error-strong">
          {error}
        </p>
      )}
      <ul className="flex flex-col gap-2">
        {articulos.map((articulo) => {
          const id = `articulo-${articulo.id}`
          const elegido = articulo.id === seleccionado
          const bloqueo = bloqueados[articulo.id]
          const valor = valorSancion(articulo)
          return (
            <li key={articulo.id}>
              <label
                htmlFor={id}
                className={[
                  'flex cursor-pointer gap-3 rounded-md border p-3 transition-colors has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-primary',
                  elegido ? 'border-primary bg-primary/5' : 'border-border bg-surface hover:bg-background',
                  bloqueo ? 'cursor-not-allowed' : '',
                ].join(' ')}
              >
                <input
                  id={id}
                  type="radio"
                  name="articulo"
                  value={articulo.id}
                  checked={elegido}
                  disabled={Boolean(bloqueo)}
                  onChange={() => onSeleccionar(articulo)}
                  aria-describedby={bloqueo ? `${id}-bloqueo` : undefined}
                  className="mt-1 size-[18px] shrink-0 accent-primary focus-visible:outline-none"
                />
                <span className="flex min-w-0 flex-col gap-1">
                  <span className="flex flex-wrap items-center gap-2">
                    <span className="font-mono text-mono-data font-semibold tabular-nums text-text-main">
                      Art. {articulo.numero}
                    </span>
                    {articulo.esDemo && <InsigniaNoOficial />}
                  </span>
                  <span className={`break-words text-body-md ${bloqueo ? 'text-text-muted' : 'text-text-main'}`}>
                    {articulo.descripcion}
                  </span>
                  <span className="text-body-sm text-text-muted">
                    {etiquetaTipoSancion[articulo.tipoSancion]}
                    {valor && <span className="font-mono tabular-nums"> · {valor}</span>} · A{' '}
                    {etiquetaSujeto[articulo.sujeto].toLowerCase()} · {etiquetaEfecto[articulo.efecto]}
                  </span>
                  {bloqueo && (
                    <span id={`${id}-bloqueo`} className="text-body-sm text-text-muted">
                      {bloqueo}
                    </span>
                  )}
                </span>
              </label>
            </li>
          )
        })}
      </ul>
    </fieldset>
  )
}
