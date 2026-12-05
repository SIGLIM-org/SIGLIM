import { useId, useState, type FormEvent } from 'react'
import { Button } from '@/components/ui/Button'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { CampoTexto } from '@/components/ui/CampoTexto'
import { useCanchas } from '@/features/canchas/api'
import { useClubes } from '@/features/organizacion/api'
import type { FiltroReporte } from '@/features/reportes/catalogo'
import { useSesionActual } from '@/features/seguridad/ProveedorSesionActual'
import { tienePermiso } from '@/features/seguridad/permisos'
import { useTemporadas } from '@/features/temporadas/api'

type Valores = Record<string, string>

const CONSULTAR_CANCHAS = 'canchas.cancha:CONSULTAR'

type PropsCatalogo = {
  id: string
  filtro: FiltroReporte
  valor: string
  onCambiar: (valor: string) => void
  error?: string
}

/** Opciones `{id, nombre}` de un catálogo; si no se pueden leer, el filtro queda deshabilitado. */
function SeleccionCatalogo({
  id,
  filtro,
  valor,
  onCambiar,
  opciones,
  cargando,
  conError,
}: PropsCatalogo & { opciones?: { id: string; nombre: string }[]; cargando: boolean; conError: boolean }) {
  return (
    <CampoSeleccion
      id={id}
      etiqueta={filtro.etiqueta}
      value={valor}
      disabled={conError}
      ayuda={conError ? 'No se pudo cargar la lista; el filtro no está disponible.' : undefined}
      onChange={(evento) => onCambiar(evento.target.value)}
    >
      <option value="">{cargando ? 'Cargando…' : 'Todas'}</option>
      {opciones?.map((opcion) => (
        <option key={opcion.id} value={opcion.id}>
          {opcion.nombre}
        </option>
      ))}
    </CampoSeleccion>
  )
}

function CampoTemporada(props: PropsCatalogo) {
  const consulta = useTemporadas(0, 100)
  return (
    <SeleccionCatalogo
      {...props}
      opciones={consulta.data?.contenido}
      cargando={consulta.isPending}
      conError={consulta.isError}
    />
  )
}

function CampoClub(props: PropsCatalogo) {
  const consulta = useClubes({ pagina: 0, tamano: 100 })
  return (
    <SeleccionCatalogo
      {...props}
      opciones={consulta.data?.contenido}
      cargando={consulta.isPending}
      conError={consulta.isError}
    />
  )
}

/**
 * Cancha: sin `canchas.cancha:CONSULTAR` el filtro no se ofrece (DEF-12, O-1). Antes se mostraba
 * deshabilitado con «No se pudo cargar la lista», que parecía un error del reporte.
 */
function CampoCancha(props: PropsCatalogo) {
  const { yo } = useSesionActual()
  return tienePermiso(yo.permisos, CONSULTAR_CANCHAS) ? <CampoCanchaConPermiso {...props} /> : null
}

function CampoCanchaConPermiso(props: PropsCatalogo) {
  const consulta = useCanchas({ pagina: 0, tamano: 100 })
  return (
    <SeleccionCatalogo
      {...props}
      opciones={consulta.data?.contenido}
      cargando={consulta.isPending}
      conError={consulta.isError}
    />
  )
}

function Campo({ id, filtro, valor, onCambiar, error }: PropsCatalogo) {
  switch (filtro.tipo) {
    case 'TEMPORADA':
      return <CampoTemporada id={id} filtro={filtro} valor={valor} onCambiar={onCambiar} />
    case 'CLUB':
      return <CampoClub id={id} filtro={filtro} valor={valor} onCambiar={onCambiar} />
    case 'CANCHA':
      return <CampoCancha id={id} filtro={filtro} valor={valor} onCambiar={onCambiar} />
    case 'LISTA':
      return (
        <CampoSeleccion
          id={id}
          etiqueta={filtro.etiqueta}
          value={valor}
          onChange={(evento) => onCambiar(evento.target.value)}
        >
          <option value="">Todos</option>
          {filtro.valores?.map((opcion) => (
            <option key={opcion.valor} value={opcion.valor}>
              {opcion.etiqueta}
            </option>
          ))}
        </CampoSeleccion>
      )
    default:
      return (
        <CampoTexto
          id={id}
          etiqueta={filtro.etiqueta}
          type={filtro.tipo === 'FECHA' ? 'date' : 'text'}
          maxLength={filtro.tipo === 'TEXTO' ? 60 : undefined}
          value={valor}
          error={error}
          onChange={(evento) => onCambiar(evento.target.value)}
        />
      )
  }
}

type Props = {
  filtros: readonly FiltroReporte[]
  /** Filtros aplicados, los de la URL. */
  aplicados: Valores
  onAplicar: (valores: Valores) => void
}

/** Solo los filtros con valor, recortados: un filtro vacío no filtra (convenciones §6.12). */
export function conValor(valores: Valores): Valores {
  return Object.fromEntries(
    Object.entries(valores)
      .map(([clave, valor]) => [clave, valor.trim()])
      .filter(([, valor]) => valor !== ''),
  )
}

/**
 * Filtros del reporte elegido (B-06, RF-091). Se editan como borrador y llegan a la URL, y con ello
 * a la API, al pulsar «Aplicar filtros»; si la URL cambia, el borrador se vuelve a tomar de ella.
 */
export function FiltrosReporte({ filtros, aplicados, onAplicar }: Props) {
  const id = useId()
  const [borrador, setBorrador] = useState(aplicados)
  const [previos, setPrevios] = useState(aplicados)
  const [errorRango, setErrorRango] = useState<string>()

  if (JSON.stringify(aplicados) !== JSON.stringify(previos)) {
    setPrevios(aplicados)
    setBorrador(aplicados)
    setErrorRango(undefined)
  }

  const aplicar = (evento: FormEvent) => {
    evento.preventDefault()

    if (borrador.desde && borrador.hasta && borrador.desde > borrador.hasta) {
      setErrorRango('«Hasta» no puede ser anterior a «Desde». Corrige una de las dos fechas.')
      return
    }

    onAplicar(conValor(borrador))
  }

  const limpiar = () => {
    setBorrador({})
    setErrorRango(undefined)
    onAplicar({})
  }

  return (
    <form noValidate aria-label="Filtros del reporte" onSubmit={aplicar} className="flex flex-col gap-4">
      <div className="grid items-start gap-3 sm:grid-cols-2 xl:grid-cols-4">
        {filtros.map((filtro) => (
          <Campo
            key={filtro.nombre}
            id={`${id}-${filtro.nombre}`}
            filtro={filtro}
            valor={borrador[filtro.nombre] ?? ''}
            error={filtro.nombre === 'hasta' ? errorRango : undefined}
            onCambiar={(valor) => {
              setErrorRango(undefined)
              setBorrador((actual) => ({ ...actual, [filtro.nombre]: valor }))
            }}
          />
        ))}
      </div>
      <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
        <Button variante="secundario" onClick={limpiar}>
          Limpiar
        </Button>
        <Button type="submit">Aplicar filtros</Button>
      </div>
    </form>
  )
}
