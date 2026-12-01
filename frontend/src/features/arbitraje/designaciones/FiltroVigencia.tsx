type Props = {
  /** `undefined` lista todas; `true`, solo las vigentes; `false`, solo las que perdieron vigencia. */
  vigente: boolean | undefined
  /** Quien lo usa vuelve a la página 0 al cambiar el filtro. */
  onCambiar: (vigente: boolean | undefined) => void
}

const opciones: { texto: string; valor: boolean | undefined }[] = [
  { texto: 'Todas', valor: undefined },
  { texto: 'Vigentes', valor: true },
  { texto: 'Sin vigencia', valor: false },
]

/**
 * Filtro «Todas / Vigentes / Sin vigencia» del historial de designaciones (B-10.2, DEC-264): tres
 * botones con `aria-pressed`, cada uno alcanzable con Tab.
 *
 * Refs: B-10.2, F-24, RF-024, DEC-264
 */
export function FiltroVigencia({ vigente, onCambiar }: Props) {
  return (
    <div
      role="group"
      aria-label="Filtrar por vigencia"
      className="flex w-full gap-1 rounded-md bg-background p-1 sm:inline-flex sm:w-auto"
    >
      {opciones.map(({ texto, valor }) => {
        const activa = vigente === valor

        return (
          <button
            key={texto}
            type="button"
            aria-pressed={activa}
            onClick={() => onCambiar(valor)}
            className={[
              'min-h-11 flex-1 rounded-md px-2 text-label-md whitespace-nowrap transition-colors sm:flex-none sm:px-3',
              activa
                ? 'bg-surface text-text-main shadow-sm'
                : 'text-text-muted hover:text-text-main',
            ].join(' ')}
          >
            {texto}
          </button>
        )
      })}
    </div>
  )
}
