-- =====================================================================================================
-- M-14 · Destinatarios de avisos fuera del ámbito de quien publica el evento (H-17.2)
--
-- Motivo: los avisos se escriben en la transacción de quien publica el evento (ADR-0010 §1). Al devolver
-- la cédula, esa sesión es la del árbitro (rol ARBITRO, ámbito PROPIO) y la política perfiles_leer
-- (id = usuario_actual() OR es_usuario_liga()) le oculta el perfil del capturista. Sin poder leer
-- perfiles.activo, el aviso CEDULA_DEVUELTA no encontraba destinatario (DEC-231). Desactivar un perfil
-- no revoca sus asignaciones, así que la asignación activa no basta para saber si sigue activo.
--
-- Efecto:
--   1. perfil_activo(uuid): SECURITY DEFINER de lectura mínima. Solo dice si el perfil existe y está
--      activo (NULL si no existe), sin nombre, correo ni persona (RNF-012). La ejecuta solo siglim_app.
--   2. No cambia ninguna tabla, política ni dato.
--
-- Regla: no se editan las migraciones ya aplicadas (supabase/README.md, ADR-0004).
-- Refs: H-17.2, DEC-231, DEC-233, RF-123, RF-142, RNF-012, ADR-0010, ADR-0014
-- =====================================================================================================

CREATE FUNCTION siglim.perfil_activo(p_perfil uuid) RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = siglim, pg_temp
AS $$ SELECT activo FROM perfiles WHERE id = p_perfil $$;

COMMENT ON FUNCTION siglim.perfil_activo(uuid) IS
  'Verdadero si el perfil está activo; NULL si no existe. Aunque RLS no muestre el perfil, para dirigir los avisos de M-14 (DEC-231, DEC-233). No devuelve datos personales (RNF-012).';

REVOKE EXECUTE ON FUNCTION siglim.perfil_activo(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION siglim.perfil_activo(uuid) TO siglim_app;
