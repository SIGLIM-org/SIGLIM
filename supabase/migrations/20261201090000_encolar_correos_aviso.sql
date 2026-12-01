-- =====================================================================================================
-- M-14 · Bandeja de salida de correos de los avisos (B-32.1)
--
-- Motivo: el correo de un aviso se encola en la transacción de quien publica el evento (ADR-0010 §1),
-- igual que el aviso. Al devolver la cédula esa sesión es la del árbitro (rol ARBITRO, ámbito PROPIO), y la
-- política perfiles_leer (id = usuario_actual() OR es_usuario_liga()) le oculta el perfil del capturista,
-- así que un INSERT ... SELECT correo FROM perfiles omitiría su correo sin error (DEC-233, DEC-267).
--
-- Efecto:
--   1. encolar_correos_aviso(uuid[], varchar, text): SECURITY DEFINER. Escribe en correos_salientes un
--      correo por cada aviso de la lista creado en esta misma transacción (creada_en = now()) cuyo
--      perfil está activo y tiene correo, y devuelve cuántos encoló. Nunca devuelve correos ni otros datos
--      personales (RNF-012). No encola dos veces el mismo aviso. La ejecuta solo siglim_app.
--   2. No cambia ninguna tabla, política ni dato.
--
-- Regla: no se editan las migraciones ya aplicadas (supabase/README.md, ADR-0004).
-- Refs: B-32.1, RF-143, RNF-004, RNF-012, DEC-233, DEC-267, ADR-0010, ADR-0014
-- =====================================================================================================

CREATE FUNCTION siglim.encolar_correos_aviso(p_notificaciones uuid[], p_asunto varchar, p_cuerpo text)
RETURNS integer
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = siglim, pg_temp
AS $$
DECLARE
  v_total integer;
BEGIN
  INSERT INTO correos_salientes (notificacion_id, destinatario, asunto, cuerpo)
  SELECT n.id, btrim(p.correo), p_asunto, p_cuerpo
    FROM notificaciones n
    JOIN perfiles p ON p.id = n.perfil_id
   WHERE n.id = ANY (p_notificaciones)
     AND n.creada_en = now()
     AND p.activo
     AND nullif(btrim(p.correo), '') IS NOT NULL
     AND NOT EXISTS (SELECT 1 FROM correos_salientes c WHERE c.notificacion_id = n.id);
  GET DIAGNOSTICS v_total = ROW_COUNT;
  RETURN v_total;
END $$;

COMMENT ON FUNCTION siglim.encolar_correos_aviso(uuid[], varchar, text) IS
  'Encola en correos_salientes el correo de los avisos creados en esta transacción para perfiles activos con correo, aunque RLS no muestre los perfiles (B-32.1, DEC-267). Devuelve cuántos encoló, nunca los correos (RNF-012).';

REVOKE EXECUTE ON FUNCTION siglim.encolar_correos_aviso(uuid[], varchar, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION siglim.encolar_correos_aviso(uuid[], varchar, text) TO siglim_app;
