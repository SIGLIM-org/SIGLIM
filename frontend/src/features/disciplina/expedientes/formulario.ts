import type { Articulo } from '@/features/disciplina/tipos'
import type { BorradorSancion } from '@/features/disciplina/expedientes/efectos'
import type { ResolverExpedientePeticion, SancionPeticion } from '@/features/disciplina/expedientes/tipos'

export const FUNDAMENTOS_MINIMO = 10
export const FUNDAMENTOS_MAXIMO = 4000
const SMALLINT_MAXIMO = 32767
const MONTO_MAXIMO = 9999999999.99

export type FormularioResolucion = {
  sinSancion: boolean
  articulo: Articulo | null
  fundamentos: string
  sanciones: BorradorSancion[]
}

/** Errores por campo con las mismas claves que `errores[].campo` del backend (`sanciones[0].partidos`). */
export type ErroresFormulario = Record<string, string>

export type Validacion =
  | { valida: true; peticion: ResolverExpedientePeticion }
  | { valida: false; errores: ErroresFormulario }

function enteroEnRango(valor: string): number | null {
  if (!/^\d+$/.test(valor.trim())) {
    return null
  }
  const numero = Number(valor)
  return numero >= 1 && numero <= SMALLINT_MAXIMO ? numero : null
}

function monto(valor: string): number | null {
  if (!/^\d+(\.\d{1,2})?$/.test(valor.trim())) {
    return null
  }
  const numero = Number(valor)
  return numero > 0 && numero <= MONTO_MAXIMO ? numero : null
}

/**
 * Valida el formulario de F-31 con las reglas del contrato (convenciones §6.9) y arma la petición. El
 * backend vuelve a validar todo: esto solo evita un viaje con errores evidentes.
 */
export function validarResolucion(formulario: FormularioResolucion): Validacion {
  const errores: ErroresFormulario = {}
  const fundamentos = formulario.fundamentos.trim()

  if (fundamentos.length < FUNDAMENTOS_MINIMO || fundamentos.length > FUNDAMENTOS_MAXIMO) {
    errores.fundamentos = `Escribe los fundamentos en ${FUNDAMENTOS_MINIMO} a ${FUNDAMENTOS_MAXIMO} caracteres.`
  }

  if (formulario.sinSancion) {
    return Object.keys(errores).length > 0
      ? { valida: false, errores }
      : { valida: true, peticion: { fundamentos, sinSancion: true, sanciones: [] } }
  }

  const articulo = formulario.articulo
  if (!articulo) {
    errores.articuloId = 'Elige el artículo del reglamento. Sin artículo, el expediente sigue en revisión.'
    return { valida: false, errores }
  }
  if (formulario.sanciones.length === 0) {
    errores.sanciones = 'Agrega al menos una sanción o resuelve sin sanción.'
  }

  const vistos = new Set<string>()
  const sanciones: SancionPeticion[] = formulario.sanciones.map((borrador, indice) => {
    const campo = `sanciones[${indice}]`
    const sancion: SancionPeticion = {}

    if (!borrador.sujetoId) {
      errores[campo] = 'Elige a quién se sanciona.'
    } else if (vistos.has(borrador.sujetoId)) {
      errores[campo] = 'Ya hay otra sanción para esta misma persona o equipo.'
    } else {
      vistos.add(borrador.sujetoId)
      if (articulo.sujeto === 'JUGADOR') {
        sancion.personaId = borrador.sujetoId
      } else {
        sancion.equipoId = borrador.sujetoId
      }
    }

    if (articulo.tipoSancion === 'SUSPENSION_PARTIDOS') {
      const partidos = enteroEnRango(borrador.partidos)
      if (partidos === null) {
        errores[`${campo}.partidos`] = `Indica de 1 a ${SMALLINT_MAXIMO} partidos.`
      } else {
        sancion.partidos = partidos
      }
    } else if (articulo.tipoSancion === 'PERDIDA_PUNTOS') {
      const puntos = enteroEnRango(borrador.puntos)
      if (puntos === null) {
        errores[`${campo}.puntos`] = `Indica de 1 a ${SMALLINT_MAXIMO} puntos.`
      } else {
        sancion.puntos = puntos
      }
    } else if (articulo.tipoSancion === 'MULTA') {
      const valor = monto(borrador.monto)
      if (valor === null) {
        errores[`${campo}.monto`] = 'Indica un monto mayor que cero, con hasta dos decimales.'
      } else {
        sancion.monto = valor
      }
    }

    if (!borrador.vigenteDesde) {
      errores[`${campo}.vigenteDesde`] = 'Indica desde cuándo aplica.'
    } else {
      sancion.vigenteDesde = borrador.vigenteDesde
    }
    if (articulo.tipoSancion !== 'SUSPENSION_PARTIDOS' && borrador.vigenteHasta) {
      if (borrador.vigenteDesde && borrador.vigenteHasta < borrador.vigenteDesde) {
        errores[`${campo}.vigenteHasta`] = 'No puede ser anterior al inicio de la vigencia.'
      } else {
        sancion.vigenteHasta = borrador.vigenteHasta
      }
    }
    return sancion
  })

  return Object.keys(errores).length > 0
    ? { valida: false, errores }
    : { valida: true, peticion: { articuloId: articulo.id, fundamentos, sinSancion: false, sanciones } }
}
