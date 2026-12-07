-- =====================================================================================================
-- M-08 · El árbitro designado ve los jugadores de la cédula de su partido (DEF-15)
--
-- Motivo: en «Validación de la cédula» el árbitro central (rol ARBITRO, ámbito PROPIO, sin club) veía
-- «Sin jugadores alineados» y «Sin eventos capturados» aunque la cédula los tenía. Las alineaciones y los
-- eventos se leen con JOIN a registros_jugador y personas, y sus políticas (registros_leer: club visible o
-- titular; personas_leer: persona_visible o creador) no le dan visibilidad al árbitro, así que RLS
-- descartaba las filas. El árbitro aprobaba sin ver lo que aprobaba (RF-123, VAL-021).
--
-- Efecto:
--   1. es_arbitro_de_cedula_de_registro(uuid) y es_arbitro_de_cedula_de_persona(uuid): SECURITY DEFINER,
--      como las demás funciones de visibilidad. Verdadero si la sesión es un árbitro con designación
--      vigente (perfil activo) en un partido cuya cédula alinea ese registro o esa persona, o la involucra
--      en una incidencia. Incluye a los asistentes [PROPUESTA]: DEC-221 ya les deja consultar la cédula
--      (solo el central la aprueba, RF-123), y sin esta cláusula la verían vacía igual que el central.
--   2. registros_leer y personas_leer agregan esa cláusula. Un árbitro no designado en el partido, los
--      clubes ajenos y los jugadores siguen sin ver esas filas ([PROPUESTA] de CedulaService: la cédula no
--      se muestra a los clubes antes de oficializarse).
--   3. No cambia ninguna tabla, dato ni política de escritura.
--
-- Regla: no se editan las migraciones ya aplicadas (supabase/README.md, ADR-0004).
-- Refs: DEF-15, T-05, RF-123, VAL-021, DEC-221, DEC-222, DEC-223, RNF-012, ADR-0007, ADR-0014
-- =====================================================================================================

CREATE FUNCTION siglim.es_arbitro_de_cedula_de_registro(p_registro uuid) RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = siglim, pg_temp
AS $$
  SELECT EXISTS (
    SELECT 1
      FROM alineaciones al
      JOIN cedulas c ON c.id = al.cedula_id
      JOIN designaciones d ON d.partido_id = c.partido_id AND d.vigente
      JOIN arbitros a ON a.id = d.arbitro_id
      JOIN perfiles pf ON pf.persona_id = a.persona_id AND pf.activo
     WHERE al.registro_jugador_id = p_registro
       AND pf.id = usuario_actual())
$$;

COMMENT ON FUNCTION siglim.es_arbitro_de_cedula_de_registro(uuid) IS
  'M-08 · Verdadero si la sesión es un árbitro designado (vigente) en un partido cuya cédula alinea el registro (DEF-15, RF-123, VAL-021, DEC-221).';

CREATE FUNCTION siglim.es_arbitro_de_cedula_de_persona(p_persona uuid) RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = siglim, pg_temp
AS $$
  SELECT EXISTS (
    SELECT 1
      FROM cedulas c
      JOIN designaciones d ON d.partido_id = c.partido_id AND d.vigente
      JOIN arbitros a ON a.id = d.arbitro_id
      JOIN perfiles pf ON pf.persona_id = a.persona_id AND pf.activo
     WHERE pf.id = usuario_actual()
       AND (EXISTS (SELECT 1 FROM alineaciones al
                      JOIN registros_jugador r ON r.id = al.registro_jugador_id
                     WHERE al.cedula_id = c.id AND r.persona_id = p_persona)
         OR EXISTS (SELECT 1 FROM incidencias i
                      JOIN incidencia_involucrados ii ON ii.incidencia_id = i.id
                     WHERE i.cedula_id = c.id AND ii.persona_id = p_persona)))
$$;

COMMENT ON FUNCTION siglim.es_arbitro_de_cedula_de_persona(uuid) IS
  'M-08 · Verdadero si la sesión es un árbitro designado (vigente) en un partido cuya cédula alinea a la persona o la involucra en una incidencia (DEF-15, RF-123, VAL-021, DEC-221).';

REVOKE EXECUTE ON FUNCTION siglim.es_arbitro_de_cedula_de_registro(uuid) FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION siglim.es_arbitro_de_cedula_de_persona(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION siglim.es_arbitro_de_cedula_de_registro(uuid) TO siglim_app;
GRANT EXECUTE ON FUNCTION siglim.es_arbitro_de_cedula_de_persona(uuid) TO siglim_app;

DROP POLICY registros_leer ON siglim.registros_jugador;
CREATE POLICY registros_leer ON siglim.registros_jugador FOR SELECT TO siglim_app
  USING (siglim.club_visible(siglim.club_de_equipo(equipo_id))
      OR siglim.es_titular(persona_id)
      OR siglim.es_arbitro_de_cedula_de_registro(id));

DROP POLICY personas_leer ON siglim.personas;
CREATE POLICY personas_leer ON siglim.personas FOR SELECT TO siglim_app
  USING (siglim.persona_visible(id)
      OR creado_por = siglim.usuario_actual()
      OR siglim.es_arbitro_de_cedula_de_persona(id));
