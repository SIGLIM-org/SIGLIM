-- =====================================================================================================
-- M-08 · El árbitro designado ve el nombre del capturista de la cédula (DEF-17)
--
-- Motivo: en la bandeja «Cédulas por validar» y en la validación, el árbitro (rol ARBITRO, ámbito PROPIO)
-- veía «Capturista: —». La consulta lee el nombre con LEFT JOIN a perfiles, y la política perfiles_leer
-- (id = usuario_actual() OR es_usuario_liga()) le oculta el perfil del capturista, así que el JOIN
-- regresaba nulo. Es el mismo patrón que perfil_activo (20261129120000) y que DEF-15.
--
-- Efecto:
--   1. nombre_capturista(uuid): SECURITY DEFINER de lectura mínima. Devuelve solo perfiles.nombre_mostrado
--      del capturista de la cédula, y solo si la sesión es de la liga, es el propio capturista o es un
--      árbitro con designación vigente en el partido (perfil activo). Sin correo ni persona (RNF-012), y
--      sin abrir la fila completa del perfil como lo haría una cláusula en perfiles_leer. Incluye a los
--      asistentes [PROPUESTA], como DEF-15: DEC-221 ya les deja consultar la cédula.
--   2. No cambia ninguna tabla, política ni dato.
--
-- Regla: no se editan las migraciones ya aplicadas (supabase/README.md, ADR-0004).
-- Refs: DEF-17, T-05, DEC-221, DEC-222, RF-123, RNF-012, ADR-0014
-- =====================================================================================================

CREATE FUNCTION siglim.nombre_capturista(p_cedula uuid) RETURNS varchar
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = siglim, pg_temp
AS $$
  SELECT pf.nombre_mostrado
    FROM cedulas c
    JOIN perfiles pf ON pf.id = c.capturista_id
   WHERE c.id = p_cedula
     AND (es_usuario_liga()
          OR c.capturista_id = usuario_actual()
          OR EXISTS (SELECT 1 FROM designaciones d
                       JOIN arbitros a ON a.id = d.arbitro_id
                      WHERE d.partido_id = c.partido_id AND d.vigente
                        AND a.persona_id = persona_usuario()))
$$;

COMMENT ON FUNCTION siglim.nombre_capturista(uuid) IS
  'M-08 · Nombre mostrado del capturista de la cédula para la liga, el propio capturista o un árbitro designado (vigente) en el partido; NULL para los demás (DEF-17, DEC-221, DEC-222, RNF-012).';

REVOKE EXECUTE ON FUNCTION siglim.nombre_capturista(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION siglim.nombre_capturista(uuid) TO siglim_app;
