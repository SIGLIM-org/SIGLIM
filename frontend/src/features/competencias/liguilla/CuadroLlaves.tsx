import { useId } from 'react'
import { nombreRonda, origenesPendientes } from '@/features/competencias/liguilla/etiquetas'
import { TarjetaLlave } from '@/features/competencias/liguilla/TarjetaLlave'
import type { Llave } from '@/features/competencias/liguilla/tipos'

type Props = {
  rondas: number
  llaves: readonly Llave[]
  puedeProgramar: boolean
  onProgramar: (llave: Llave) => void
}

/**
 * Cuadro de cruces de B-05 (DEC-305): en escritorio, una columna por ronda con las llaves repartidas a lo
 * alto para que cada cruce quede entre los dos que lo alimentan; en celular, una lista por ronda con su
 * encabezado. Sin arrastrar ni hacer zoom.
 */
export function CuadroLlaves({ rondas, llaves, puedeProgramar, onProgramar }: Props) {
  const id = useId()
  const numeros = Array.from({ length: rondas }, (_, indice) => indice + 1)

  return (
    <div className="flex flex-col gap-6 lg:flex-row lg:gap-4 lg:overflow-x-auto lg:pb-2">
      {numeros.map((ronda) => {
        const deLaRonda = llaves
          .filter((llave) => llave.ronda === ronda)
          .sort((primera, segunda) => primera.orden - segunda.orden)
        const nombre = nombreRonda(ronda, rondas)

        return (
          <section
            key={ronda}
            aria-labelledby={`${id}-ronda-${ronda}`}
            className="flex flex-col gap-3 lg:min-w-56 lg:flex-1"
          >
            <header className="flex items-baseline justify-between gap-2 border-b border-border pb-2">
              <h3 id={`${id}-ronda-${ronda}`} className="text-headline-sm text-text-main">
                {nombre}
              </h3>
              <span className="text-body-sm text-text-muted">
                {deLaRonda.length === 1 ? '1 llave' : `${deLaRonda.length} llaves`}
              </span>
            </header>
            <ol className="flex flex-col gap-3 lg:flex-1 lg:justify-around">
              {deLaRonda.map((llave) => (
                <li key={llave.id ?? `${llave.ronda}-${llave.orden}`}>
                  <TarjetaLlave
                    llave={llave}
                    origenes={origenesPendientes(llave, llaves)}
                    puedeProgramar={puedeProgramar}
                    onProgramar={onProgramar}
                  />
                </li>
              ))}
            </ol>
          </section>
        )
      })}
    </div>
  )
}
