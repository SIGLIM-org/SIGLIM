import { useId, useState, type FormEvent } from 'react'
import { CircleAlert } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { CampoTexto } from '@/components/ui/CampoTexto'
import { MAXIMO_MOTIVO, MINIMO_MOTIVO } from '@/components/ui/ModalMotivo'
import { useDialogoModal } from '@/components/ui/useDialogoModal'
import { CampoCasilla } from '@/features/disciplina/CampoCasilla'
import { useExpediente, useExpedientes } from '@/features/disciplina/expedientes/api'
import type { Resolucion } from '@/features/disciplina/expedientes/tipos'
import { useCorregirResultado } from '@/features/partidos/api'
import { textoMarcador } from '@/features/partidos/resultado'
import type { PartidoDetalle, VersionResultado } from '@/features/partidos/tipos'
import { formatearFechaHora } from '@/features/temporadas/fechas'
import { ApiError } from '@/lib/api/ApiError'

type Props = {
  partido: PartidoDetalle
  vigente: VersionResultado
  onCerrar: () => void
}

type Campo = 'expediente' | 'golesLocal' | 'golesVisitante' | 'penales' | 'motivo'
type Errores = Partial<Record<Campo, string>>

const GOLES_MAXIMOS = 99

/** La resolución que manda en el expediente: la más reciente (la del recurso, si lo hubo). */
function resolucionVigente(resoluciones: readonly Resolucion[]): Resolucion | null {
  return resoluciones.reduce<Resolucion | null>(
    (ultima, resolucion) => (ultima === null || resolucion.resueltaEn > ultima.resueltaEn ? resolucion : ultima),
    null,
  )
}

/** Entero de 0 a 99, o `null` si el texto no lo es. */
function goles(texto: string): number | null {
  if (!/^\d{1,2}$/.test(texto.trim())) {
    return null
  }
  const valor = Number(texto)
  return valor <= GOLES_MAXIMOS ? valor : null
}

/**
 * Corrección del resultado oficial por resolución (F-25, RF-052, VAL-010, DEC-290, DEC-301). Se elige un
 * expediente resuelto de la temporada del partido y se usa su resolución más reciente; una dictada
 * sin sanción no corrige resultados. La versión vigente se conserva como anterior (RN-024). Los
 * rechazos del backend se muestran en el campo que los causa, sin códigos internos (DEC-63): VAL-010
 * en el expediente, RF-047 en los penales (también el empate sin penales de la liguilla, B-25.2) y el
 * resto, como RF-080 si la corrección cambia al ganador de una llave ya avanzada, como error general.
 */
export function ModalCorregirResultado({ partido, vigente, onCerrar }: Props) {
  const dialogoRef = useDialogoModal()
  const id = useId()
  const correccion = useCorregirResultado(partido)
  const expedientes = useExpedientes({ estado: 'RESUELTO', temporadaId: partido.temporada.id, pagina: 0, tamano: 100 })
  const opciones = expedientes.data?.contenido ?? []
  const delPartido = opciones.find((expediente) => expediente.partido?.id === partido.id)
  const [elegido, setElegido] = useState<string | null>(null)
  const expedienteId = elegido ?? delPartido?.id ?? ''
  const expediente = useExpediente(expedienteId)
  const resolucion = expediente.data ? resolucionVigente(expediente.data.resoluciones) : null
  const [golesLocal, setGolesLocal] = useState(String(vigente.golesLocal))
  const [golesVisitante, setGolesVisitante] = useState(String(vigente.golesVisitante))
  const [penalesLocal, setPenalesLocal] = useState(vigente.penalesLocal === null ? '' : String(vigente.penalesLocal))
  const [penalesVisitante, setPenalesVisitante] = useState(
    vigente.penalesVisitante === null ? '' : String(vigente.penalesVisitante),
  )
  const [porDefault, setPorDefault] = useState(vigente.porDefault)
  const [motivo, setMotivo] = useState('')
  const [errores, setErrores] = useState<Errores>({})
  const [errorGeneral, setErrorGeneral] = useState<string | null>(null)
  const guardando = correccion.isPending
  const empate = goles(golesLocal) !== null && goles(golesLocal) === goles(golesVisitante)
  const sinSancion = resolucion?.sinSancion === true

  const limpiar = (campo: Campo) => setErrores(({ [campo]: _quitado, ...resto }) => resto)

  const enviar = (evento: FormEvent<HTMLFormElement>) => {
    evento.preventDefault()
    const encontrados: Errores = {}
    const local = goles(golesLocal)
    const visitante = goles(golesVisitante)
    const conPenales = empate && (penalesLocal.trim() !== '' || penalesVisitante.trim() !== '')
    const penLocal = goles(penalesLocal)
    const penVisitante = goles(penalesVisitante)

    if (!expedienteId) {
      encontrados.expediente = 'Elige el expediente cuya resolución ordena la corrección.'
    } else if (!resolucion) {
      encontrados.expediente = 'Espera a que cargue la resolución del expediente.'
    } else if (sinSancion) {
      encontrados.expediente = 'Esta resolución se dictó sin sanción: no ordena corregir un resultado.'
    }
    if (local === null) {
      encontrados.golesLocal = `Escribe los goles, de 0 a ${GOLES_MAXIMOS}.`
    }
    if (visitante === null) {
      encontrados.golesVisitante = `Escribe los goles, de 0 a ${GOLES_MAXIMOS}.`
    }
    if (conPenales && (penLocal === null || penVisitante === null)) {
      encontrados.penales = `Escribe los penales de los dos equipos, de 0 a ${GOLES_MAXIMOS}, o deja ambos vacíos.`
    }
    if (motivo.trim().length < MINIMO_MOTIVO) {
      encontrados.motivo = `Escribe un motivo de al menos ${MINIMO_MOTIVO} caracteres.`
    }
    setErrores(encontrados)
    setErrorGeneral(null)

    if (Object.keys(encontrados).length > 0 || local === null || visitante === null || !resolucion) {
      return
    }

    correccion.mutate(
      {
        resolucionId: resolucion.id,
        golesLocal: local,
        golesVisitante: visitante,
        ...(conPenales && penLocal !== null && penVisitante !== null && {
          penalesLocal: penLocal,
          penalesVisitante: penVisitante,
        }),
        porDefault,
        motivo: motivo.trim(),
      },
      {
        onSuccess: onCerrar,
        onError: (error) => {
          if (!(error instanceof ApiError)) {
            setErrorGeneral('No se pudo corregir el resultado. Intenta de nuevo.')
            return
          }
          const { codigo, detail } = error.problema
          if (codigo === 'VAL-010') {
            setErrores({ expediente: detail })
          } else if (codigo === 'RN-021') {
            setErrores({ motivo: detail })
          } else if (codigo === 'RF-047') {
            setErrores({ penales: detail })
          } else {
            setErrorGeneral(detail)
          }
        },
      },
    )
  }

  const ayudaExpediente = expedientes.isError
    ? 'No se pudieron cargar los expedientes resueltos. Cierra e intenta de nuevo.'
    : expedientes.isPending
      ? 'Cargando los expedientes resueltos de la temporada…'
      : opciones.length === 0
        ? `No hay expedientes resueltos en ${partido.temporada.nombre}.`
        : `Expedientes resueltos de ${partido.temporada.nombre}. Se usa su resolución más reciente.`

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
      className="m-auto max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] max-w-lg overflow-y-auto rounded-lg border border-border bg-surface p-0 text-text-main shadow-overlay backdrop:bg-surface-dark/50"
    >
      <form onSubmit={enviar} noValidate className="flex flex-col gap-4 p-5 sm:p-6">
        <div>
          <h2 id={`${id}-titulo`} className="text-balance text-headline-md">
            Corregir resultado
          </h2>
          <p id={`${id}-descripcion`} className="mt-1 text-body-md text-text-muted">
            {partido.equipoLocal.nombre} vs. {partido.equipoVisitante.nombre}. El resultado vigente,{' '}
            <span className="whitespace-nowrap font-mono tabular-nums text-text-main">{textoMarcador(vigente)}</span>, se conserva
            como versión {vigente.version} y la tabla contará la corrección.
          </p>
        </div>

        <div className="flex flex-col gap-2">
          <CampoSeleccion
            id={`${id}-expediente`}
            etiqueta="Expediente que ordena la corrección"
            required
            value={expedienteId}
            disabled={guardando || (expedientes.isSuccess && opciones.length === 0)}
            error={errores.expediente}
            ayuda={ayudaExpediente}
            onChange={(evento) => {
              setElegido(evento.target.value)
              limpiar('expediente')
            }}
          >
            <option value="">Elige un expediente</option>
            {opciones.map((opcion) => (
              <option key={opcion.id} value={opcion.id}>
                {opcion.partido
                  ? `${opcion.folio} · ${opcion.partido.local.nombre} vs. ${opcion.partido.visitante.nombre}`
                  : `${opcion.folio} · Expediente manual`}
              </option>
            ))}
          </CampoSeleccion>
          {expedienteId && (
            <div aria-live="polite" className="rounded-md bg-background px-3 py-2 text-body-sm">
              {expediente.isPending ? (
                <p className="text-text-muted">Cargando la resolución…</p>
              ) : expediente.isError || !resolucion ? (
                <p className="text-error-strong">No se pudo leer la resolución de este expediente.</p>
              ) : (
                <>
                  <p className="text-text-main">
                    Resolución del <span className="font-mono tabular-nums">{formatearFechaHora(resolucion.resueltaEn)}</span>
                    {resolucion.articulo && ` · Art. ${resolucion.articulo.numero}`}
                  </p>
                  {sinSancion ? (
                    <p className="mt-1 flex items-start gap-1.5 text-warning-strong">
                      <CircleAlert aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
                      Se dictó sin sanción: no puede corregir un resultado.
                    </p>
                  ) : (
                    <p className="mt-1 text-text-muted">
                      {resolucion.sanciones.length === 1 ? '1 sanción' : `${resolucion.sanciones.length} sanciones`}
                    </p>
                  )}
                </>
              )}
            </div>
          )}
        </div>

        <fieldset className="flex flex-col gap-3">
          <legend className="mb-1 text-label-md">Resultado corregido</legend>
          <div className="grid grid-cols-2 gap-3">
            <CampoTexto
              id={`${id}-goles-local`}
              etiqueta={`Goles de ${partido.equipoLocal.nombre}`}
              inputMode="numeric"
              autoComplete="off"
              required
              value={golesLocal}
              disabled={guardando}
              error={errores.golesLocal}
              onChange={(evento) => {
                setGolesLocal(evento.target.value)
                limpiar('golesLocal')
              }}
            />
            <CampoTexto
              id={`${id}-goles-visitante`}
              etiqueta={`Goles de ${partido.equipoVisitante.nombre}`}
              inputMode="numeric"
              autoComplete="off"
              required
              value={golesVisitante}
              disabled={guardando}
              error={errores.golesVisitante}
              onChange={(evento) => {
                setGolesVisitante(evento.target.value)
                limpiar('golesVisitante')
              }}
            />
          </div>
          {empate && (
            <div className="flex flex-col gap-1">
              <div className="grid grid-cols-2 gap-3">
                <CampoTexto
                  id={`${id}-penales-local`}
                  etiqueta={`Penales de ${partido.equipoLocal.nombre}`}
                  inputMode="numeric"
                  autoComplete="off"
                  value={penalesLocal}
                  disabled={guardando}
                  aria-invalid={errores.penales ? true : undefined}
                  onChange={(evento) => {
                    setPenalesLocal(evento.target.value)
                    limpiar('penales')
                  }}
                />
                <CampoTexto
                  id={`${id}-penales-visitante`}
                  etiqueta={`Penales de ${partido.equipoVisitante.nombre}`}
                  inputMode="numeric"
                  autoComplete="off"
                  value={penalesVisitante}
                  disabled={guardando}
                  aria-invalid={errores.penales ? true : undefined}
                  onChange={(evento) => {
                    setPenalesVisitante(evento.target.value)
                    limpiar('penales')
                  }}
                />
              </div>
              {errores.penales ? (
                <p role="alert" className="text-body-sm text-error-strong">
                  {errores.penales}
                </p>
              ) : (
                <p className="text-body-sm text-text-muted">Si hubo tanda de penales. En la liguilla, un empate se define con penales.</p>
              )}
            </div>
          )}
          <CampoCasilla
            id={`${id}-por-default`}
            etiqueta="Partido perdido por default"
            descripcion="Márcalo si la resolución da el partido por perdido a un equipo."
            checked={porDefault}
            disabled={guardando}
            onChange={setPorDefault}
          />
        </fieldset>

        <div className="flex flex-col gap-1">
          <label htmlFor={`${id}-motivo`} className="text-label-md">
            Motivo <span className="text-error" aria-hidden="true">*</span>
          </label>
          <textarea
            id={`${id}-motivo`}
            value={motivo}
            required
            rows={3}
            maxLength={MAXIMO_MOTIVO}
            disabled={guardando}
            aria-invalid={errores.motivo ? true : undefined}
            aria-describedby={errores.motivo ? `${id}-motivo-error ${id}-motivo-ayuda` : `${id}-motivo-ayuda`}
            onChange={(evento) => {
              setMotivo(evento.target.value)
              limpiar('motivo')
            }}
            className="min-h-11 rounded-md border border-border bg-surface px-3 py-2 text-body-md aria-invalid:border-error"
          />
          <p id={`${id}-motivo-ayuda`} className="flex justify-between gap-2 text-body-sm text-text-muted">
            <span>Queda en la versión nueva. Mínimo {MINIMO_MOTIVO} caracteres.</span>
            <span className="font-mono">
              {motivo.trim().length}/{MAXIMO_MOTIVO}
            </span>
          </p>
          {errores.motivo && (
            <p id={`${id}-motivo-error`} role="alert" className="text-body-sm text-error-strong">
              {errores.motivo}
            </p>
          )}
        </div>

        {errorGeneral && (
          <p role="alert" className="rounded-md border border-error/30 bg-error/8 p-3 text-body-md text-error-strong">
            {errorGeneral}
          </p>
        )}

        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button variante="secundario" onClick={onCerrar} disabled={guardando}>
            Cancelar
          </Button>
          <Button type="submit" cargando={guardando}>
            Corregir resultado
          </Button>
        </div>
      </form>
    </dialog>
  )
}
