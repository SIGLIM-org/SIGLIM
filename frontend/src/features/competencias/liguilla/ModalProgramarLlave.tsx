import { useId, useMemo, useState, type FormEvent } from 'react'
import { CircleAlert, Info, RotateCw } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { CampoTexto } from '@/components/ui/CampoTexto'
import { useDialogoModal } from '@/components/ui/useDialogoModal'
import { useCanchas } from '@/features/canchas/api'
import { etiquetaUbicacion } from '@/features/canchas/etiquetas'
import { useCrearPartidoDeLlave, useInvalidarLiguilla } from '@/features/competencias/liguilla/api'
import type { Llave } from '@/features/competencias/liguilla/tipos'
import { useCrearJornada, useJornadas } from '@/features/programacion/api'
import { etiquetaEstadoJornada } from '@/features/programacion/etiquetas'
import { aIsoConDesplazamiento } from '@/features/programacion/fechas'
import type { Jornada } from '@/features/programacion/tipos'
import { ApiError } from '@/lib/api/ApiError'

/** Valor del selector para «Nueva: Jornada M de la liguilla». */
const NUEVA = 'nueva'

type Props = {
  grupoId: string
  faseId: string
  /** Llave programable: con sus dos equipos, sin partido activo ni ganador. */
  llave: Llave
  /** «Cuartos de final», «Final»… */
  ronda: string
  onCerrar: () => void
  /** Número de la jornada de la liguilla en la que quedó el partido. */
  onProgramado: (numeroJornada: number) => void
}

type Errores = Partial<Record<'jornada' | 'canchaId' | 'inicio', string>>

/**
 * Programar el partido de una llave desde B-05 (DEC-306, §6.7, DEC-296). Los equipos son fijos (A local,
 * B visitante); se elige una jornada de la fase en borrador o una nueva con el siguiente número de la fase,
 * la cancha y el inicio. Si la jornada nueva se creó pero el partido falló, el modal la conserva elegida para
 * que reintentar no cree otra. El envío y la aprobación de la jornada siguen en F-22.
 */
export function ModalProgramarLlave({ grupoId, faseId, llave, ronda, onCerrar, onProgramado }: Props) {
  const dialogoRef = useDialogoModal()
  const id = useId()
  const jornadas = useJornadas(grupoId)
  const canchas = useCanchas({ pagina: 0, tamano: 100, activa: true })
  const crearJornada = useCrearJornada()
  const crearPartido = useCrearPartidoDeLlave(grupoId)
  const invalidarLiguilla = useInvalidarLiguilla(grupoId)
  const [jornadaElegida, setJornadaElegida] = useState<string | null>(null)
  /** Jornada que este modal ya creó: se reutiliza al reintentar el partido. */
  const [jornadaCreada, setJornadaCreada] = useState<Jornada | null>(null)
  const [canchaId, setCanchaId] = useState('')
  const [inicio, setInicio] = useState('')
  const [errores, setErrores] = useState<Errores>({})
  const [errorGeneral, setErrorGeneral] = useState<string | null>(null)
  const guardando = crearJornada.isPending || crearPartido.isPending

  const delaFase = useMemo(() => {
    const lista = (jornadas.data?.contenido ?? []).filter((jornada) => jornada.faseId === faseId)

    if (jornadaCreada && !lista.some(({ id: jornada }) => jornada === jornadaCreada.id)) {
      lista.push(jornadaCreada)
    }

    return lista.sort((primera, segunda) => primera.numero - segunda.numero)
  }, [jornadas.data, faseId, jornadaCreada])
  const enBorrador = delaFase.filter(({ estadoPublicacion }) => estadoPublicacion === 'BORRADOR')
  const cerradas = delaFase.filter(({ estadoPublicacion }) => estadoPublicacion !== 'BORRADOR')
  const numeroNueva = delaFase.reduce((mayor, { numero }) => Math.max(mayor, numero), 0) + 1
  const jornadaId = jornadaElegida ?? enBorrador.at(-1)?.id ?? NUEVA
  const equipoA = llave.equipoA
  const equipoB = llave.equipoB

  const limpiar = (campo: keyof Errores) => {
    setErrores(({ [campo]: _quitado, ...resto }) => resto)
    setErrorGeneral(null)
  }

  const alFallar = (error: unknown, quien: 'jornada' | 'partido') => {
    if (!(error instanceof ApiError)) {
      setErrorGeneral(
        quien === 'jornada'
          ? 'No se pudo crear la jornada de la liguilla. Revisa tu conexión e intenta de nuevo.'
          : 'No se pudo programar el partido. Revisa tu conexión e intenta de nuevo.',
      )
      return
    }

    setErrores({
      canchaId: error.mensajeDe('canchaId'),
      inicio: error.mensajeDe('inicio'),
      jornada: error.mensajeDe('numero'),
    })
    setErrorGeneral(error.problema.detail)
  }

  const registrarPartido = (jornada: Pick<Jornada, 'id' | 'numero'>) => {
    if (!equipoA || !equipoB || !llave.id) {
      return
    }

    crearPartido.mutate(
      {
        jornadaId: jornada.id,
        peticion: {
          equipoLocalId: equipoA.id,
          equipoVisitanteId: equipoB.id,
          canchaId,
          inicio: aIsoConDesplazamiento(inicio),
          llaveId: llave.id,
        },
      },
      {
        onSuccess: () => onProgramado(jornada.numero),
        onError: (error) => alFallar(error, 'partido'),
      },
    )
  }

  const alEnviar = (evento: FormEvent<HTMLFormElement>) => {
    evento.preventDefault()
    const encontrados: Errores = {}

    if (!canchaId) {
      encontrados.canchaId = 'Elige la cancha.'
    }
    if (!inicio) {
      encontrados.inicio = 'Indica la fecha y la hora de inicio.'
    }
    if (jornadas.isPending || jornadas.isError) {
      encontrados.jornada = 'Espera a que carguen las jornadas de la liguilla.'
    }

    setErrores(encontrados)
    setErrorGeneral(null)

    if (Object.keys(encontrados).length > 0) {
      return
    }

    if (jornadaId !== NUEVA) {
      const jornada = delaFase.find(({ id: candidata }) => candidata === jornadaId)

      if (jornada) {
        registrarPartido(jornada)
      }
      return
    }

    crearJornada.mutate(
      { grupoId, faseId, numero: numeroNueva },
      {
        onSuccess: (jornada) => {
          setJornadaCreada(jornada)
          setJornadaElegida(jornada.id)
          void invalidarLiguilla()
          registrarPartido(jornada)
        },
        onError: (error) => alFallar(error, 'jornada'),
      },
    )
  }

  const cargandoCanchas = canchas.isPending
  const opcionesCanchas = canchas.data?.contenido ?? []

  return (
    <dialog
      ref={dialogoRef}
      aria-labelledby={`${id}-titulo`}
      aria-describedby={`${id}-descripcion`}
      onCancel={(evento) => {
        evento.preventDefault()
        if (!guardando) {
          onCerrar()
        }
      }}
      className="m-auto max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] max-w-xl overflow-y-auto rounded-lg border border-border bg-surface p-0 text-text-main shadow-overlay backdrop:bg-surface-dark/50"
    >
      <form onSubmit={alEnviar} noValidate className="flex flex-col gap-4 p-5 sm:p-6">
        <div>
          <h2 id={`${id}-titulo`} className="text-balance text-headline-md">
            Programar partido de la llave
          </h2>
          <p id={`${id}-descripcion`} className="mt-1 text-body-md text-text-muted">
            {ronda} · Los equipos y la localía los fija la llave: el mejor sembrado juega de local.
          </p>
        </div>

        <p className="rounded-md border border-border bg-background px-3 py-2 text-body-lg text-text-main">
          <span className="font-semibold">{equipoA?.nombre}</span>{' '}
          <span className="text-body-sm text-text-muted">(local)</span> <span className="text-text-muted">vs.</span>{' '}
          <span className="font-semibold">{equipoB?.nombre}</span>
        </p>

        <CampoSeleccion
          id={`${id}-jornada`}
          etiqueta="Jornada"
          required
          value={jornadaId}
          disabled={guardando || jornadas.isPending || jornadaCreada !== null}
          error={errores.jornada ?? (jornadas.isError ? 'No se pudieron cargar las jornadas del grupo.' : undefined)}
          ayuda={
            jornadaCreada
              ? `La Jornada ${jornadaCreada.numero} de la liguilla ya se creó; el partido se registrará en ella.`
              : 'El partido se agrega a una jornada de la liguilla en borrador.'
          }
          onChange={(evento) => {
            setJornadaElegida(evento.target.value)
            limpiar('jornada')
          }}
        >
          {jornadas.isPending ? (
            <option value={NUEVA}>Cargando jornadas…</option>
          ) : (
            <>
              {enBorrador.map((jornada) => (
                <option key={jornada.id} value={jornada.id}>
                  Jornada {jornada.numero} de la liguilla
                </option>
              ))}
              {!jornadaCreada && <option value={NUEVA}>Nueva: Jornada {numeroNueva} de la liguilla</option>}
            </>
          )}
        </CampoSeleccion>

        {jornadas.isError && (
          <Button variante="secundario" icono={RotateCw} onClick={() => void jornadas.refetch()} className="self-start">
            Reintentar
          </Button>
        )}

        {cerradas.length > 0 && (
          <p className="flex items-start gap-2 rounded-md border border-info/30 bg-info/10 p-3 text-body-md text-info-strong">
            <Info aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
            <span>
              {cerradas
                .map(({ numero, estadoPublicacion }) => `Jornada ${numero} (${etiquetaEstadoJornada[estadoPublicacion].toLowerCase()})`)
                .join(', ')}{' '}
              ya no {cerradas.length === 1 ? 'admite' : 'admiten'} partidos: solo se agregan a una jornada en borrador.
            </span>
          </p>
        )}

        <div className="grid gap-4 sm:grid-cols-2">
          <CampoSeleccion
            id={`${id}-cancha`}
            etiqueta="Cancha"
            required
            value={canchaId}
            disabled={guardando || cargandoCanchas}
            error={errores.canchaId ?? (canchas.isError ? 'No se pudieron cargar las canchas.' : undefined)}
            ayuda={canchas.isSuccess && opcionesCanchas.length === 0 ? 'No hay canchas activas en la liga.' : undefined}
            onChange={(evento) => {
              setCanchaId(evento.target.value)
              limpiar('canchaId')
            }}
          >
            <option value="">{cargandoCanchas ? 'Cargando canchas…' : 'Elige una cancha'}</option>
            {opcionesCanchas.map((cancha) => (
              <option key={cancha.id} value={cancha.id}>
                {cancha.nombre} · {etiquetaUbicacion[cancha.ubicacion]}
              </option>
            ))}
          </CampoSeleccion>

          <CampoTexto
            id={`${id}-inicio`}
            etiqueta="Inicio"
            type="datetime-local"
            required
            value={inicio}
            disabled={guardando}
            error={errores.inicio}
            ayuda="Hora de Morelia. El fin del bloque lo calcula la liga según la categoría."
            onChange={(evento) => {
              setInicio(evento.target.value)
              limpiar('inicio')
            }}
          />
        </div>

        {errorGeneral && (
          <p
            role="alert"
            className="flex items-start gap-2 rounded-md border border-error/30 bg-error/8 p-3 text-body-md text-error-strong"
          >
            <CircleAlert aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
            <span>{errorGeneral}</span>
          </p>
        )}

        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button variante="secundario" onClick={onCerrar} disabled={guardando}>
            Cancelar
          </Button>
          <Button type="submit" cargando={guardando}>
            Programar partido
          </Button>
        </div>
      </form>
    </dialog>
  )
}
