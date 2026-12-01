import { ZONA_NEGOCIO } from '@/lib/zonaHoraria'
import type { VistaReporte } from '@/features/reportes/api'

const INSTANTE = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}/
const DIA = /^\d{4}-\d{2}-\d{2}$/

const formatoInstante = new Intl.DateTimeFormat('es-MX', {
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hour12: false,
  timeZone: ZONA_NEGOCIO,
})
const formatoDia = new Intl.DateTimeFormat('es-MX', {
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  timeZone: 'UTC',
})
const formatoNumero = new Intl.NumberFormat('es-MX')

type Celda = { texto: string; dato: boolean }

/** Texto de una celda: fechas en la zona de la liga, números con separadores y sí/no legibles. */
export function formatearCelda(valor: unknown): Celda {
  if (valor === null || valor === undefined || valor === '') {
    return { texto: '—', dato: false }
  }
  if (typeof valor === 'boolean') {
    return { texto: valor ? 'Sí' : 'No', dato: false }
  }
  if (typeof valor === 'number') {
    return { texto: formatoNumero.format(valor), dato: true }
  }
  const texto = String(valor)
  if (INSTANTE.test(texto)) {
    return { texto: formatoInstante.format(new Date(texto)), dato: true }
  }
  if (DIA.test(texto)) {
    return { texto: formatoDia.format(new Date(`${texto}T00:00:00Z`)), dato: true }
  }
  return { texto, dato: false }
}

type Props = {
  vista: VistaReporte
  actualizando: boolean
}

/**
 * Vista previa del reporte (B-06): las columnas y su orden vienen de la API, igual que en la
 * exportación. Las fechas, horas y cifras van en JetBrains Mono con números tabulares (DESIGN.md).
 * En pantallas angostas la tabla se desplaza dentro de su marco, no la página (RNF-007).
 */
export function TablaReporte({ vista, actualizando }: Props) {
  return (
    <div
      className={[
        'overflow-x-auto rounded-lg border border-border bg-surface transition-opacity',
        actualizando ? 'opacity-60' : '',
      ].join(' ')}
    >
      <table aria-busy={actualizando} aria-label={`Vista previa de ${vista.titulo}`} className="w-max min-w-full text-left">
        <thead className="border-b-2 border-border bg-background">
          <tr>
            {vista.columnas.map((columna) => (
              <th
                key={columna.clave}
                scope="col"
                className="whitespace-nowrap px-3 py-3 text-label-sm text-text-muted"
              >
                {columna.titulo}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {vista.filas.map((fila, indice) => (
            <tr key={indice} className="border-b border-border last:border-b-0 hover:bg-background">
              {vista.columnas.map((columna) => {
                const { texto, dato } = formatearCelda(fila[columna.clave])
                return (
                  <td
                    key={columna.clave}
                    className={[
                      'px-3 py-2.5 align-top text-text-main',
                      dato
                        ? 'whitespace-nowrap font-mono text-mono-data tabular-nums'
                        : 'max-w-xs text-body-md',
                    ].join(' ')}
                  >
                    {texto}
                  </td>
                )
              })}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
