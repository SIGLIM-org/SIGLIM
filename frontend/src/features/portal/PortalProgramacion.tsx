import { Link } from 'react-router'
import {
  ArrowRight,
  CalendarDays,
  ClipboardCheck,
  EyeOff,
  Goal,
  LogIn,
  RotateCcw,
  ShieldCheck,
  Trophy,
} from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { clasesBoton } from '@/components/ui/estilosBoton'
import {
  semanaActual,
  semanaAnterior,
  semanaDeParametro,
  semanaSiguiente,
  sumarDias,
} from '@/features/canchas/fechas'
import { AvisoPublicacion } from '@/features/portal/AvisoPublicacion'
import { EncabezadoPortal } from '@/features/portal/EncabezadoPortal'
import { FiltrosPortal } from '@/features/portal/FiltrosPortal'
import { ListaProgramacion } from '@/features/portal/ListaProgramacion'
import { nombreTemporada } from '@/features/portal/formato'
import { NavegadorSemana } from '@/features/portal/NavegadorSemana'
import { SinTemporada } from '@/features/portal/SinTemporada'
import { useProgramacionPublica, useTemporadaPublica } from '@/features/portal/api'
import {
  ajustarATemporada,
  cambiosDeFiltro,
  contarFiltros,
  useFiltrosPortal,
} from '@/features/portal/filtros'
import { useOpcionesEquipo } from '@/features/portal/useOpcionesEquipo'
import { esNoEncontrado } from '@/lib/api/errores'

/**
 * Inicio del portal público (ruta `/`, F-01 y F-02): la programación publicada de la semana, de lunes
 * a domingo, con navegación por semana (`?semana=<lunes>`, por omisión la actual) y filtros por
 * categoría, grupo y equipo guardados en la URL (DEC-252 a DEC-254). Solo pinta lo que devuelve el
 * backend, que solo publica jornadas aprobadas (RF-056, VAL-014); sin datos personales (RNF-012).
 * Sin temporada publicada lo dice y no consulta más (DEC-257). Los bloques informativos del portal se
 * conservan debajo.
 *
 * Refs: H-19.2, F-01, F-02, UI-020, RF-056, RF-082, RF-089, VAL-014, RNF-012, DEC-252 a DEC-255,
 * DEC-257
 */
export function PortalProgramacion() {
  const temporada = useTemporadaPublica()
  const { filtros, actualizar } = useFiltrosPortal()
  const sinTemporada = temporada.isError && esNoEncontrado(temporada.error)

  const actual = semanaActual()
  const lunes = semanaDeParametro(filtros.semana ?? null)
  const domingo = sumarDias(lunes, 6)
  const seleccion = ajustarATemporada(filtros, temporada.data)
  const programacion = useProgramacionPublica(
    { desde: lunes, hasta: domingo, ...seleccion },
    { enabled: temporada.isSuccess },
  )
  const { equipos } = useOpcionesEquipo(
    { desde: lunes, hasta: domingo },
    seleccion.categoriaId,
    seleccion.grupoId,
    'programacion',
    { enabled: temporada.isSuccess },
  )

  const irASemana = (semana: string) =>
    actualizar({ semana: semana === actual ? undefined : semana })
  const limpiarFiltros = () =>
    actualizar({ categoria: undefined, grupo: undefined, equipo: undefined })
  const conFiltros = contarFiltros(seleccion) > 0

  let contenido
  if (temporada.isPending) {
    contenido = <EstadoCarga etiqueta="Cargando la programación…" />
  } else if (sinTemporada) {
    contenido = <SinTemporada />
  } else if (temporada.isError) {
    contenido = (
      <ErrorConsulta error={temporada.error} onReintentar={() => void temporada.refetch()} />
    )
  } else if (programacion.isPending) {
    contenido = <EstadoCarga etiqueta="Cargando la programación…" />
  } else if (programacion.isError) {
    contenido = (
      <ErrorConsulta
        error={programacion.error}
        onReintentar={() => void programacion.refetch()}
      />
    )
  } else if (programacion.data.partidos.length === 0) {
    contenido = (
      <EstadoVacio
        titulo={
          conFiltros
            ? 'No hay partidos publicados para esta semana con estos filtros'
            : 'No hay partidos publicados para esta semana'
        }
        descripcion="La programación aparece cuando el Presidente aprueba la fecha. Consulta otra semana o los resultados oficiales."
        icono={CalendarDays}
        accion={
          conFiltros && (
            <Button variante="secundario" icono={RotateCcw} onClick={limpiarFiltros}>
              Limpiar filtros
            </Button>
          )
        }
      />
    )
  } else {
    contenido = <ListaProgramacion partidos={programacion.data.partidos} />
  }

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
      <EncabezadoPortal
        seccion="Programación"
        titulo="Programación de la semana"
        temporada={temporada.data ? nombreTemporada(temporada.data.nombre) : undefined}
        descripcion="Partidos aprobados por la Liga, por día y cancha. No necesitas una cuenta y el portal es de solo lectura."
        complemento={
          temporada.isSuccess && (
            <NavegadorSemana
              desde={lunes}
              hasta={domingo}
              onAnterior={() => irASemana(semanaAnterior(lunes))}
              onSiguiente={() => irASemana(semanaSiguiente(lunes))}
              onActual={() => actualizar({ semana: undefined })}
              esActual={lunes === actual}
            />
          )
        }
      />

      {temporada.isSuccess && (
        <FiltrosPortal
          categorias={temporada.data.categorias}
          equipos={equipos}
          filtros={seleccion}
          onCambiar={(filtro, valor) => actualizar(cambiosDeFiltro(filtro, valor))}
          onLimpiar={limpiarFiltros}
        />
      )}

      <AvisoPublicacion>
        <span className="font-medium">Solo se publica información aprobada.</span>{' '}
        La programación requiere la aprobación del Presidente y los resultados se
        muestran con la cédula arbitral aprobada.
      </AvisoPublicacion>

      <section
        id="programacion"
        aria-labelledby="titulo-programacion"
        className="mt-8 scroll-mt-20"
      >
        <h2 id="titulo-programacion" className="mb-4 text-headline-lg text-text-main">
          Programación publicada
        </h2>
        {contenido}
      </section>

      <section aria-labelledby="titulo-accesos" className="mt-8">
        <h2 id="titulo-accesos" className="text-headline-lg text-text-main">
          Explora el portal
        </h2>
        <p className="mt-1 text-body-md text-text-muted">
          Tres secciones de consulta, sin iniciar sesión.
        </p>

        <div className="mt-4 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          <a
            href="#programacion"
            className="group flex flex-col gap-3 rounded-lg border border-border bg-surface p-5 transition-colors hover:border-primary hover:bg-background"
          >
            <span className="grid size-10 place-items-center rounded-md bg-primary/10 text-primary">
              <CalendarDays aria-hidden="true" className="size-5" />
            </span>
            <span className="text-headline-sm text-text-main">Programación</span>
            <span className="text-body-md text-text-muted">
              Partidos de la semana por día, cancha, categoría y grupo.
            </span>
            <span className="mt-auto inline-flex items-center gap-1 text-label-md text-primary">
              Ver programación
              <ArrowRight
                aria-hidden="true"
                className="size-4 transition-transform group-hover:translate-x-0.5"
              />
            </span>
          </a>

          <Link
            to="/resultados"
            className="group flex flex-col gap-3 rounded-lg border border-border bg-surface p-5 transition-colors hover:border-primary hover:bg-background"
          >
            <span className="grid size-10 place-items-center rounded-md bg-primary/10 text-primary">
              <Goal aria-hidden="true" className="size-5" />
            </span>
            <span className="text-headline-sm text-text-main">
              Resultados oficiales
            </span>
            <span className="text-body-md text-text-muted">
              Marcadores de los partidos con cédula arbitral aprobada.
            </span>
            <span className="mt-auto inline-flex items-center gap-1 text-label-md text-primary">
              Consultar resultados
              <ArrowRight
                aria-hidden="true"
                className="size-4 transition-transform group-hover:translate-x-0.5"
              />
            </span>
          </Link>

          <Link
            to="/tabla"
            className="group flex flex-col gap-3 rounded-lg border border-border bg-surface p-5 transition-colors hover:border-primary hover:bg-background"
          >
            <span className="grid size-10 place-items-center rounded-md bg-primary/10 text-primary">
              <Trophy aria-hidden="true" className="size-5" />
            </span>
            <span className="text-headline-sm text-text-main">
              Tabla de posiciones
            </span>
            <span className="text-body-md text-text-muted">
              Posiciones calculadas por grupo a partir de los resultados
              oficiales.
            </span>
            <span className="mt-auto inline-flex items-center gap-1 text-label-md text-primary">
              Ver tabla de posiciones
              <ArrowRight
                aria-hidden="true"
                className="size-4 transition-transform group-hover:translate-x-0.5"
              />
            </span>
          </Link>
        </div>
      </section>

      <section aria-labelledby="titulo-publicacion" className="mt-8">
        <h2 id="titulo-publicacion" className="text-headline-lg text-text-main">
          Información oficial, paso a paso
        </h2>
        <p className="mt-1 max-w-3xl text-body-md text-text-muted">
          El portal solo muestra información que la Liga ya validó. Este es el
          recorrido de cada dato hasta su publicación.
        </p>

        <ol className="mt-4 grid gap-4 sm:grid-cols-3">
          <li className="flex flex-col gap-2 rounded-lg border border-border bg-surface p-5">
            <span className="grid size-10 place-items-center rounded-md bg-primary/10 text-primary">
              <ClipboardCheck aria-hidden="true" className="size-5" />
            </span>
            <span className="text-label-sm uppercase text-text-muted">Paso 1</span>
            <span className="text-headline-sm text-text-main">
              Jornada aprobada
            </span>
            <span className="text-body-md text-text-muted">
              La programación se publica cuando el Presidente aprueba la
              jornada.
            </span>
          </li>

          <li className="flex flex-col gap-2 rounded-lg border border-border bg-surface p-5">
            <span className="grid size-10 place-items-center rounded-md bg-primary/10 text-primary">
              <ShieldCheck aria-hidden="true" className="size-5" />
            </span>
            <span className="text-label-sm uppercase text-text-muted">Paso 2</span>
            <span className="text-headline-sm text-text-main">
              Cédula validada
            </span>
            <span className="text-body-md text-text-muted">
              Los resultados aparecen al aprobarse la cédula arbitral del
              partido.
            </span>
          </li>

          <li className="flex flex-col gap-2 rounded-lg border border-border bg-surface p-5">
            <span className="grid size-10 place-items-center rounded-md bg-primary/10 text-primary">
              <Trophy aria-hidden="true" className="size-5" />
            </span>
            <span className="text-label-sm uppercase text-text-muted">Paso 3</span>
            <span className="text-headline-sm text-text-main">Tabla calculada</span>
            <span className="text-body-md text-text-muted">
              Las posiciones se calculan a partir de los resultados oficiales,
              nunca se capturan a mano.
            </span>
          </li>
        </ol>
      </section>

      <section className="mt-8 grid gap-4 lg:grid-cols-2">
        <div className="flex flex-col gap-3 rounded-lg border border-border bg-surface p-5">
          <span className="grid size-10 place-items-center rounded-md bg-primary/10 text-primary">
            <LogIn aria-hidden="true" className="size-5" />
          </span>
          <h2 className="text-headline-md text-text-main">Acceso para la Liga</h2>
          <p className="text-body-md text-text-muted">
            Autoridades, clubes, árbitros y jugadores registrados acceden a la
            aplicación interna con su cuenta.
          </p>
          <Link
            to="/login"
            className={`${clasesBoton('primario')} mt-auto self-start`}
          >
            Iniciar sesión
          </Link>
        </div>

        <div className="flex flex-col gap-3 rounded-lg border border-border bg-surface p-5">
          <span className="grid size-10 place-items-center rounded-md bg-primary/10 text-primary">
            <EyeOff aria-hidden="true" className="size-5" />
          </span>
          <h2 className="text-headline-md text-text-main">Privacidad</h2>
          <p className="text-body-md text-text-muted">
            El portal no publica datos personales, salvo los que su titular
            autorizó para difusión.
          </p>
          <Link
            to="/aviso-de-privacidad"
            className={`${clasesBoton('secundario')} mt-auto self-start`}
          >
            Consultar aviso de privacidad
          </Link>
        </div>
      </section>
    </div>
  )
}
