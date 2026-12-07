import { useId } from 'react'
import { RotateCcw } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { etiquetaSujeto } from '@/features/disciplina/etiquetas'
import type { FiltroSanciones } from '@/features/disciplina/expedientes/tipos'
import type { SujetoSancion } from '@/features/disciplina/tipos'

const estados = { vigentes: 'Vigentes', 'no-vigentes': 'Cumplidas o revocadas', todas: 'Todas' } as const
const publicaciones = { todas: 'Todas', publicadas: 'Publicadas', 'sin-publicar': 'Sin publicar' } as const

type Estado = keyof typeof estados
type Publicacion = keyof typeof publicaciones

/** Filtros de la lista guardados en la URL; `pagina` cuenta desde 1. */
export type FiltrosUrl = {
  estado: Estado
  publicacion: Publicacion
  sujeto?: SujetoSancion
  categoria?: string
  club?: string
  pagina: number
}

export type Opcion = { id: string; nombre: string }

const esClave = <T extends object>(objeto: T, valor: string | null): valor is Extract<keyof T, string> =>
  valor !== null && Object.prototype.hasOwnProperty.call(objeto, valor)

export function leerFiltros(parametros: URLSearchParams): FiltrosUrl {
  const estado = parametros.get('estado')
  const publicacion = parametros.get('publicacion')
  const sujeto = parametros.get('sujeto')
  const pagina = Number.parseInt(parametros.get('pagina') ?? '', 10)
  return {
    estado: esClave(estados, estado) ? estado : 'vigentes',
    publicacion: esClave(publicaciones, publicacion) ? publicacion : 'todas',
    sujeto: esClave(etiquetaSujeto, sujeto) ? sujeto : undefined,
    categoria: parametros.get('categoria') || undefined,
    club: parametros.get('club') || undefined,
    pagina: Number.isInteger(pagina) && pagina > 1 ? pagina : 1,
  }
}

/** Parámetros de `GET /sanciones` comunes a la lista y a sus opciones (sin categoría, club ni página). */
export function filtroBase({ estado, publicacion, sujeto }: FiltrosUrl): FiltroSanciones {
  return {
    vigente: estado === 'todas' ? undefined : estado === 'vigentes',
    sujeto,
    publicada: publicacion === 'todas' ? undefined : publicacion === 'publicadas',
  }
}

/** ¿Hay filtros además del estado? Decide el texto del estado vacío. */
export function hayFiltros({ publicacion, sujeto, categoria, club }: FiltrosUrl): boolean {
  return publicacion !== 'todas' || Boolean(sujeto || categoria || club)
}

type Props = {
  filtros: FiltrosUrl
  categorias: Opcion[]
  clubes: Opcion[]
  /** La consulta de opciones falló: los combos de categoría y club se deshabilitan con una ayuda. */
  sinOpciones: boolean
  onCambiar: (clave: 'estado' | 'publicacion' | 'sujeto' | 'categoria' | 'club', valor: string) => void
  onRestablecer: () => void
}

/** Filtros de la lista de castigados (B-20.2, UI-016); las opciones de categoría y club salen de DEC-289. */
export function FiltrosCastigados({ filtros, categorias, clubes, sinOpciones, onCambiar, onRestablecer }: Props) {
  const id = useId()
  const ayuda = sinOpciones ? 'No se pudieron cargar las opciones.' : undefined
  const modificados = filtros.estado !== 'vigentes' || hayFiltros(filtros)

  return (
    <div className="grid gap-4 rounded-lg border border-border bg-surface p-4 sm:grid-cols-2 lg:grid-cols-3 lg:items-end">
      <CampoSeleccion id={`${id}-estado`} etiqueta="Estado" value={filtros.estado} onChange={(e) => onCambiar('estado', e.target.value)}>
        {Object.entries(estados).map(([valor, texto]) => (
          <option key={valor} value={valor}>
            {texto}
          </option>
        ))}
      </CampoSeleccion>
      <CampoSeleccion
        id={`${id}-publicacion`}
        etiqueta="Publicación"
        value={filtros.publicacion}
        onChange={(e) => onCambiar('publicacion', e.target.value)}
      >
        {Object.entries(publicaciones).map(([valor, texto]) => (
          <option key={valor} value={valor}>
            {texto}
          </option>
        ))}
      </CampoSeleccion>
      <CampoSeleccion id={`${id}-sujeto`} etiqueta="Sujeto" value={filtros.sujeto ?? ''} onChange={(e) => onCambiar('sujeto', e.target.value)}>
        <option value="">Todos los sujetos</option>
        {Object.entries(etiquetaSujeto).map(([valor, texto]) => (
          <option key={valor} value={valor}>
            {texto}
          </option>
        ))}
      </CampoSeleccion>
      <SelectorOpcion id={`${id}-categoria`} etiqueta="Categoría" todas="Todas las categorías" valor={filtros.categoria}
        opciones={categorias} ayuda={ayuda} onCambiar={(valor) => onCambiar('categoria', valor)} />
      <SelectorOpcion id={`${id}-club`} etiqueta="Club" todas="Todos los clubes" valor={filtros.club}
        opciones={clubes} ayuda={ayuda} onCambiar={(valor) => onCambiar('club', valor)} />
      <Button variante="secundario" icono={RotateCcw} onClick={onRestablecer} disabled={!modificados}>
        Restablecer
      </Button>
    </div>
  )
}

type PropsSelector = {
  id: string
  etiqueta: string
  todas: string
  valor: string | undefined
  opciones: Opcion[]
  ayuda: string | undefined
  onCambiar: (valor: string) => void
}

function SelectorOpcion({ id, etiqueta, todas, valor, opciones, ayuda, onCambiar }: PropsSelector) {
  const conocida = opciones.some((opcion) => opcion.id === valor)
  return (
    <CampoSeleccion id={id} etiqueta={etiqueta} value={valor ?? ''} ayuda={ayuda} disabled={Boolean(ayuda)}
      onChange={(e) => onCambiar(e.target.value)}>
      <option value="">{todas}</option>
      {valor && !conocida && <option value={valor}>Opción elegida</option>}
      {opciones.map((opcion) => (
        <option key={opcion.id} value={opcion.id}>
          {opcion.nombre}
        </option>
      ))}
    </CampoSeleccion>
  )
}
