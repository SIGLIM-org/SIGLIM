import type { Articulo, SujetoSancion } from '@/features/disciplina/tipos'
import type { Involucrado } from '@/features/disciplina/expedientes/tipos'
import { formatearFecha } from '@/features/temporadas/fechas'
import { ZONA_NEGOCIO } from '@/lib/zonaHoraria'

/** Sanción como la captura el formulario de F-31; los textos vacíos son valores sin capturar. */
export type BorradorSancion = {
  /** `personaId` o `equipoId` del involucrado elegido; vacío mientras no se elige. */
  sujetoId: string
  partidos: string
  puntos: string
  monto: string
  /** Día `AAAA-MM-DD`. */
  vigenteDesde: string
  vigenteHasta: string
}

/**
 * Tono de un efecto en la vista previa: `bloqueo` impide jugar o programar, `calculo` cambia la tabla,
 * `cobro` genera un cobro en Tesorería, `pendiente` queda registrado sin efecto automático todavía.
 */
export type TonoEfecto = 'bloqueo' | 'calculo' | 'cobro' | 'pendiente'

export type EfectoSancion = { tono: TonoEfecto; texto: string }

export type VistaPreviaSancion = {
  /** A quién se sanciona, o «Sin elegir». */
  sancionado: string
  /** «Suspensión por 3 partidos», «Multa de $500.00». */
  sancion: string
  vigencia: string
  efectos: EfectoSancion[]
}

const formatoDiaNegocio = new Intl.DateTimeFormat('en-CA', {
  timeZone: ZONA_NEGOCIO,
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
})

const formatoMoneda = new Intl.NumberFormat('es-MX', { style: 'currency', currency: 'MXN' })

/**
 * Hoy `AAAA-MM-DD` en la zona de negocio: el mismo día con que el backend fija `vigenteDesde` por
 * omisión (RF-063). Usa `Date.now()` para que las pruebas fijen el reloj.
 */
export function hoyEnMexico(): string {
  return formatoDiaNegocio.format(new Date(Date.now()))
}

/** Involucrados que el artículo puede sancionar: personas para JUGADOR, equipos para EQUIPO (RF-058). */
export function sancionables(sujeto: SujetoSancion, involucrados: readonly Involucrado[]): Involucrado[] {
  if (sujeto === 'JUGADOR') {
    return involucrados.filter((involucrado) => involucrado.personaId !== null)
  }
  if (sujeto === 'EQUIPO') {
    return involucrados.filter((involucrado) => involucrado.equipoId !== null)
  }
  // [PROPUESTA] El detalle no trae el club de los equipos involucrados: a un club no se le sanciona aquí.
  return []
}

export function idDeInvolucrado(involucrado: Involucrado): string {
  return involucrado.personaId ?? involucrado.equipoId ?? ''
}

/** Borrador inicial: los valores del artículo y la vigencia desde hoy (RF-063). */
export function borradorInicial(articulo: Articulo, sujetoId: string, hoy: string): BorradorSancion {
  return {
    sujetoId,
    partidos: articulo.partidosSuspension === null ? '' : String(articulo.partidosSuspension),
    puntos: articulo.puntos === null ? '' : String(articulo.puntos),
    monto: articulo.montoMulta === null ? '' : String(articulo.montoMulta),
    vigenteDesde: hoy,
    vigenteHasta: '',
  }
}

function plural(cantidad: number, singular: string, pluralTexto: string) {
  return `${cantidad} ${cantidad === 1 ? singular : pluralTexto}`
}

function entero(valor: string): number | null {
  return /^\d+$/.test(valor.trim()) ? Number(valor) : null
}

function descripcionSancion(articulo: Articulo, borrador: BorradorSancion): string {
  switch (articulo.tipoSancion) {
    case 'SUSPENSION_PARTIDOS': {
      const partidos = entero(borrador.partidos)
      return partidos ? `Suspensión por ${plural(partidos, 'partido', 'partidos')}` : 'Suspensión por partidos'
    }
    case 'PERDIDA_PUNTOS': {
      const puntos = entero(borrador.puntos)
      return puntos ? `Pérdida de ${plural(puntos, 'punto', 'puntos')}` : 'Pérdida de puntos'
    }
    case 'MULTA': {
      const monto = Number(borrador.monto)
      return borrador.monto.trim() && Number.isFinite(monto) && monto > 0
        ? `Multa de ${formatoMoneda.format(monto)}`
        : 'Multa'
    }
    case 'PERDIDA_PARTIDO':
      return 'Pérdida del partido'
    case 'BAJA':
      return 'Baja'
  }
}

function vigencia(articulo: Articulo, borrador: BorradorSancion): string {
  const desde = borrador.vigenteDesde ? formatearFecha(borrador.vigenteDesde) : 'la fecha de la resolución'
  if (articulo.tipoSancion === 'SUSPENSION_PARTIDOS') {
    const partidos = entero(borrador.partidos)
    return `Desde el ${desde} hasta cumplir ${partidos ? plural(partidos, 'partido', 'partidos') : 'sus partidos'}`
  }
  return borrador.vigenteHasta
    ? `Del ${desde} al ${formatearFecha(borrador.vigenteHasta)}`
    : `Desde el ${desde}, sin fecha de fin`
}

/** A quién se carga el cobro de la multa, como lo decide `CobroMultaService` (B-23.1, [PROPUESTA]). */
const CARGO_MULTA: Record<SujetoSancion, string> = {
  JUGADOR: 'del club y el equipo de su registro',
  EQUIPO: 'del equipo y su club',
  CLUB: 'del club',
}

/**
 * Lo que de verdad hace el sistema con la sanción en cuanto se emite. Solo afirma efectos que existen:
 * la suspensión o baja de un jugador bloquea su alineación (RF-064, RN-057); la de un equipo, su
 * programación; la baja de un equipo lo da de baja y, si el artículo lo indica, otorga por default sus
 * partidos pendientes (RF-130, RF-132); el efecto retroactivo de un jugador hace perder a su equipo los
 * partidos jugados en que lo alineó (RF-131); la pérdida de puntos se descuenta en la tabla calculada;
 * la multa genera su cobro pendiente en Tesorería en la misma transacción (RF-133, B-23.1).
 * Lo demás queda registrado sin efecto automático todavía (H-28), y se dice (B-22.1, DEC-302).
 */
function efectosDe(articulo: Articulo, borrador: BorradorSancion): EfectoSancion[] {
  const efectos: EfectoSancion[] = []
  const impide = articulo.tipoSancion === 'SUSPENSION_PARTIDOS' || articulo.tipoSancion === 'BAJA'

  if (impide && articulo.sujeto === 'JUGADOR') {
    efectos.push({ tono: 'bloqueo', texto: 'No podrá alinearse en ninguna cédula mientras la sanción esté vigente.' })
  } else if (impide && articulo.sujeto === 'EQUIPO') {
    if (articulo.tipoSancion === 'BAJA') {
      efectos.push({ tono: 'bloqueo', texto: 'El equipo queda dado de baja al emitir la resolución.' })
    }
    efectos.push({ tono: 'bloqueo', texto: 'No se le podrán programar partidos mientras la sanción esté vigente.' })
    if (articulo.tipoSancion === 'BAJA' && articulo.otorgaDefaultRestantes) {
      efectos.push({
        tono: 'calculo',
        texto: 'Sus partidos pendientes de la temporada se dan por ganados al rival con el marcador por default.',
      })
    }
  } else if (articulo.tipoSancion === 'PERDIDA_PUNTOS') {
    const puntos = entero(borrador.puntos)
    efectos.push({
      tono: 'calculo',
      texto: `Se ${puntos === 1 ? 'descontará' : 'descontarán'} ${puntos ? plural(puntos, 'punto', 'puntos') : 'los puntos'} en la tabla de posiciones.`,
    })
  } else if (articulo.tipoSancion === 'MULTA') {
    efectos.push({ tono: 'cobro', texto: `Se genera un cobro pendiente en Tesorería por el monto, a cargo ${CARGO_MULTA[articulo.sujeto]}.` })
  } else if (articulo.tipoSancion === 'PERDIDA_PARTIDO') {
    efectos.push({ tono: 'pendiente', texto: 'Queda registrada; el resultado del partido no cambia solo.' })
  }
  if (articulo.efecto === 'RETROACTIVO' && articulo.sujeto === 'JUGADOR') {
    efectos.push({
      tono: 'calculo',
      texto:
        'Su equipo pierde por default los partidos ya jugados de la temporada en que lo alineó; los que ya había perdido no cambian.',
    })
  } else if (articulo.efecto === 'RETROACTIVO') {
    efectos.push({
      tono: 'pendiente',
      texto: 'El efecto retroactivo sobre partidos ya jugados todavía no se aplica solo.',
    })
  }
  return efectos
}

/** Vista previa de cada sanción del formulario, en su orden («Terminado cuando: vista previa de efectos»). */
export function vistaPrevia(
  articulo: Articulo,
  borradores: readonly BorradorSancion[],
  involucrados: readonly Involucrado[],
): VistaPreviaSancion[] {
  return borradores.map((borrador) => {
    const elegido = involucrados.find((involucrado) => idDeInvolucrado(involucrado) === borrador.sujetoId)
    return {
      sancionado: elegido ? (elegido.nombre ?? 'Persona sin acceso a sus datos') : 'Sin elegir',
      sancion: descripcionSancion(articulo, borrador),
      vigencia: vigencia(articulo, borrador),
      efectos: efectosDe(articulo, borrador),
    }
  })
}
