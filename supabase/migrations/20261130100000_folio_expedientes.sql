-- =====================================================================================================
-- M-09 · Consecutivo del folio de los expedientes abiertos al aprobar una cédula (H-27.1)
--
-- Motivo: los expedientes por incidencia se abren en la transacción de quien aprueba la cédula
-- (RF-057, RF-125, ADR-0006). Esa sesión suele ser la del árbitro central (rol ARBITRO, ámbito PROPIO):
-- la política expedientes_leer (expediente_visible) le oculta los expedientes de la liga, así que no
-- puede calcular el siguiente folio contándolos, y el folio es único por liga (UNIQUE (liga_id, folio)).
--
-- Efecto:
--   1. siguiente_consecutivo_expediente(uuid, text): SECURITY DEFINER de lectura mínima. Toma un candado
--      de transacción por liga y prefijo (serializa dos aprobaciones simultáneas) y devuelve el mayor
--      consecutivo numérico de los folios de la liga con ese prefijo, más uno. Solo devuelve el número:
--      ningún dato del expediente, de la incidencia ni de personas (RNF-012). La ejecuta solo siglim_app.
--   2. No cambia ninguna tabla, política ni dato. El formato del folio lo arma el backend.
--
-- Regla: no se editan las migraciones ya aplicadas (supabase/README.md, ADR-0004).
-- Refs: H-27.1, RF-057, RF-125, RN-046, RNF-012, ADR-0006, ADR-0014
-- =====================================================================================================

CREATE FUNCTION siglim.siguiente_consecutivo_expediente(p_liga uuid, p_prefijo text) RETURNS integer
LANGUAGE plpgsql VOLATILE SECURITY DEFINER
SET search_path = siglim, pg_temp
AS $$
BEGIN
  PERFORM pg_advisory_xact_lock(hashtextextended('siglim.expedientes.folio:' || p_liga || ':' || p_prefijo, 0));
  RETURN coalesce((
    SELECT max(substr(folio, length(p_prefijo) + 1)::integer)
      FROM expedientes
     WHERE liga_id = p_liga
       AND left(folio, length(p_prefijo)) = p_prefijo
       AND substr(folio, length(p_prefijo) + 1) ~ '^[0-9]{1,9}$'), 0) + 1;
END $$;

COMMENT ON FUNCTION siglim.siguiente_consecutivo_expediente(uuid, text) IS
  'Siguiente consecutivo de los folios de expediente de la liga con ese prefijo, con candado de transacción, aunque RLS no muestre los expedientes (H-27.1, RF-057). Solo el número, sin datos personales (RNF-012).';

REVOKE EXECUTE ON FUNCTION siglim.siguiente_consecutivo_expediente(uuid, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION siglim.siguiente_consecutivo_expediente(uuid, text) TO siglim_app;
