import { useCallback, useId, type KeyboardEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { ClipboardCheck, ShieldOff } from 'lucide-react'
import { clasesBoton } from '@/components/ui/estilosBoton'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { HistorialArbitro } from '@/features/arbitraje/designaciones/HistorialArbitro'
import { JornadaDesignaciones } from '@/features/arbitraje/designaciones/JornadaDesignaciones'
import { ListaJornadasSemana } from '@/features/arbitraje/designaciones/ListaJornadasSemana'
import { NavegadorSemana } from '@/features/arbitraje/designaciones/NavegadorSemana'
import { usePermisosDesignacion } from '@/features/arbitraje/designaciones/permisos'
import { RUTA_MIS_DESIGNACIONES } from '@/features/arbitraje/designaciones/rutas'
import { semanaActual, semanaDeParametro } from '@/features/canchas/fechas'
import { useSesionActual } from '@/features/seguridad/ProveedorSesionActual'
import { tienePermisoPropio } from '@/layouts/navegacion'

export { RUTA_DESIGNACIONES } from '@/features/arbitraje/designaciones/rutas'

type Vista = 'jornadas' | 'historial'

const pestanas: { vista: Vista; texto: string }[] = [
  { vista: 'jornadas', texto: 'Jornadas' },
  { vista: 'historial', texto: 'Historial por árbitro' },
]

/**
 * Designación de árbitros F-24 (H-14.2, UI-025, DEC-209 a DEC-211). La Comisión de Arbitraje elige
 * la semana (`?semana=`, el lunes) y abre una jornada (`?jornadaId=`) para designar al central y a
 * los asistentes de cada partido. Una jornada llegada por URL se muestra aunque falte la semana.
 *
 * Con consultar, dos pestañas (B-10.2, DEC-263): «Jornadas», la vista anterior, e «Historial por
 * árbitro» (`?vista=historial&arbitroId=`). Un `?vista` desconocido muestra «Jornadas». Ir al
 * historial conserva `semana` y `jornadaId`, y volver a «Jornadas» solo quita `vista` y
 * `arbitroId`, así que regresa a la misma semana o jornada. Las pestañas se recorren con las
 * flechas, Inicio y Fin. Cada tarjeta de partido abre su propio historial.
 *
 * Refs: RF-023, RF-024, RF-115, RF-039, RF-022, VAL-019, RN-021, DEC-201 a DEC-204, DEC-263
 */
export function PantallaDesignaciones() {
  const id = useId()
  const { consultar, editar } = usePermisosDesignacion()
  const { yo } = useSesionActual()
  const [parametros, setParametros] = useSearchParams()
  const jornadaId = parametros.get('jornadaId')
  const semanaParametro = parametros.get('semana')
  const semana = semanaDeParametro(semanaParametro)
  const vista: Vista = parametros.get('vista') === 'historial' ? 'historial' : 'jornadas'
  const arbitroId = parametros.get('arbitroId') || null

  const elegirArbitro = useCallback(
    (elegido: string | null) =>
      setParametros(
        (actuales) => {
          const siguientes = new URLSearchParams(actuales)
          siguientes.set('vista', 'historial')
          if (elegido) {
            siguientes.set('arbitroId', elegido)
          } else {
            siguientes.delete('arbitroId')
          }
          return siguientes
        },
        // Quitar un árbitro que ya no está disponible no deja una entrada rota en el historial.
        { replace: elegido === null },
      ),
    [setParametros],
  )

  const encabezado = (
    <header className="flex flex-col gap-1">
      <h1 className="text-display-lg-mobile text-text-main sm:text-display-lg">
        Designación de árbitros
      </h1>
      <p className="max-w-2xl text-body-md text-text-muted">
        Elige la jornada y designa al árbitro central y a los asistentes de cada partido. Los
        árbitros que no pueden designarse muestran la causa.
      </p>
    </header>
  )

  if (!consultar) {
    return (
      <div className="flex flex-col gap-6">
        {encabezado}
        <EstadoVacio
          icono={ShieldOff}
          titulo="Esta pantalla es de la Comisión de Arbitraje y de la Programación"
          descripcion="Aquí se designan los árbitros de cada partido de la liga. Tu cuenta no consulta las designaciones de la liga."
          accion={
            tienePermisoPropio(yo.permisos, 'arbitraje.designacion:CONSULTAR') ? (
              <Link to={RUTA_MIS_DESIGNACIONES} className={clasesBoton('secundario')}>
                <ClipboardCheck aria-hidden="true" className="size-4 shrink-0" />
                Ver mis designaciones
              </Link>
            ) : undefined
          }
        />
      </div>
    )
  }

  const cambiarSemana = (lunes: string | null) =>
    setParametros(lunes ? { semana: lunes } : {})

  const cambiarVista = (nueva: Vista) => {
    if (nueva === vista) {
      return
    }
    // La semana y la jornada se conservan para volver a ellas desde el historial.
    setParametros((actuales) => {
      const siguientes = new URLSearchParams(actuales)
      if (nueva === 'historial') {
        siguientes.set('vista', 'historial')
      } else {
        siguientes.delete('vista')
        siguientes.delete('arbitroId')
      }
      return siguientes
    })
  }

  /** Flechas para la pestaña vecina (circular), Inicio y Fin para la primera y la última. */
  const navegarPestanas = (evento: KeyboardEvent<HTMLDivElement>) => {
    const actual = pestanas.findIndex((pestana) => pestana.vista === vista)
    let indice: number

    if (evento.key === 'ArrowRight' || evento.key === 'ArrowLeft') {
      const paso = evento.key === 'ArrowRight' ? 1 : -1
      indice = (actual + paso + pestanas.length) % pestanas.length
    } else if (evento.key === 'Home') {
      indice = 0
    } else if (evento.key === 'End') {
      indice = pestanas.length - 1
    } else {
      return
    }

    evento.preventDefault()
    const siguiente = pestanas[indice].vista

    cambiarVista(siguiente)
    document.getElementById(`${id}-pestana-${siguiente}`)?.focus()
  }

  return (
    <div className="flex flex-col gap-6">
      {encabezado}

      <div
        role="tablist"
        aria-label="Vistas de la designación"
        onKeyDown={navegarPestanas}
        className="flex gap-1 self-start overflow-x-auto rounded-md bg-background p-1"
      >
        {pestanas.map((pestana) => (
          <button
            key={pestana.vista}
            type="button"
            role="tab"
            id={`${id}-pestana-${pestana.vista}`}
            aria-selected={vista === pestana.vista}
            aria-controls={`${id}-panel`}
            tabIndex={vista === pestana.vista ? 0 : -1}
            onClick={() => cambiarVista(pestana.vista)}
            className={[
              'min-h-11 rounded-md px-4 text-label-md whitespace-nowrap transition-colors',
              vista === pestana.vista
                ? 'bg-surface text-text-main shadow-sm'
                : 'text-text-muted hover:text-text-main',
            ].join(' ')}
          >
            {pestana.texto}
          </button>
        ))}
      </div>

      <div
        role="tabpanel"
        id={`${id}-panel`}
        aria-labelledby={`${id}-pestana-${vista}`}
        className="flex min-w-0 flex-col gap-6"
      >
        {vista === 'historial' ? (
          <HistorialArbitro arbitroId={arbitroId} onElegir={elegirArbitro} />
        ) : jornadaId ? (
          <JornadaDesignaciones
            key={jornadaId}
            jornadaId={jornadaId}
            semana={semanaParametro ? semana : null}
            editar={editar}
          />
        ) : (
          <section aria-label="Jornadas de la semana" className="flex flex-col gap-4">
            <NavegadorSemana
              semana={semana}
              esSemanaActual={semana === semanaActual()}
              onCambiar={cambiarSemana}
            />
            <ListaJornadasSemana semana={semana} />
          </section>
        )}
      </div>
    </div>
  )
}
