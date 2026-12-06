-- Comprobaciones de la semilla de demostración (../seed.sql, T-05.1) después de cargarla dos veces.
-- La prepara y la ejecuta probar_semilla.sh: antes de la primera carga hay una temporada de prueba
-- (cerrada tras probar la guarda) y un perfil con el correo de +directiva; entre las dos cargas se
-- invitan en Auth las cuentas +programador y +directiva.
\set ON_ERROR_STOP 1
SET client_min_messages = notice;

CREATE FUNCTION pg_temp.verifica(p_condicion boolean, p_texto text) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
  IF p_condicion IS NOT TRUE THEN RAISE EXCEPTION 'FALLA: %', p_texto; END IF;
  RAISE NOTICE 'OK %', p_texto;
END $$;
CREATE FUNCTION pg_temp.demo_id(p_tipo integer, p_n integer) RETURNS uuid LANGUAGE sql IMMUTABLE AS
$$ SELECT format('5eed%s-0000-4000-8000-%s', lpad(p_tipo::text, 4, '0'), lpad(p_n::text, 12, '0'))::uuid $$;
CREATE TEMP VIEW demo_partidos AS
SELECT p.* FROM siglim.partidos p JOIN siglim.jornadas j ON j.id = p.jornada_id
 WHERE j.grupo_id = pg_temp.demo_id(5, 1) AND j.fase_id IS NULL;

-- Temporada y guarda -------------------------------------------------------------------------------
SELECT pg_temp.verifica(
  (SELECT array_agg(nombre) FROM siglim.temporadas WHERE estado = 'ACTIVA') = ARRAY['Temporada Demo 2027']::varchar[],
  'RN-058: la Temporada Demo 2027 es la única ACTIVA de la liga');
SELECT pg_temp.verifica(
  (SELECT estado = 'CERRADA' AND nombre = 'Temporada de prueba (guarda)' FROM siglim.temporadas
    WHERE id = '9a000000-0000-4000-8000-000000000001'),
  'La semilla no tocó la temporada que ya existía');
SELECT pg_temp.verifica(
  (SELECT count(*) = 1 AND bool_and(version = 1 AND clasificados_liguilla = 8 AND formato_liguilla = 'PARTIDO_UNICO'
                                    AND empate_liguilla_por_penales AND vueltas = 1 AND es_demo)
     FROM siglim.parametros_temporada WHERE temporada_id = pg_temp.demo_id(1, 1)),
  'Una sola versión de parámetros [DEMO]: 8 clasificados, partido único, penales, una vuelta');
SELECT pg_temp.verifica(
  (SELECT array_agg(c.nombre || ':' || ct.dias_juego::text ORDER BY c.nombre)
     FROM siglim.categorias_temporada ct JOIN siglim.categorias c ON c.id = ct.categoria_id
    WHERE ct.temporada_id = pg_temp.demo_id(1, 1)) = ARRAY['Femenil (demo):{6}', 'Libre (demo):{7}'],
  'Categorías Libre (domingo) y Femenil (sábado)');

-- Organización, registros, canchas y árbitros --------------------------------------------------------
SELECT pg_temp.verifica((SELECT count(*) FROM siglim.clubes WHERE id::text LIKE '5eed0009-%' AND nombre LIKE '% (demo)') = 8,
  '8 clubes con sufijo (demo)');
SELECT pg_temp.verifica((SELECT count(*) FROM siglim.afiliaciones WHERE temporada_id = pg_temp.demo_id(1, 1) AND estado = 'APROBADA') = 8
                    AND (SELECT count(*) FROM siglim.afiliacion_categorias WHERE afiliacion_id::text LIKE '5eed0010-%') = 14,
  '8 afiliaciones aprobadas con 14 categorías inscritas');
SELECT pg_temp.verifica((SELECT count(*) FROM siglim.equipos WHERE grupo_id = pg_temp.demo_id(5, 1)) = 10
                    AND (SELECT count(*) FROM siglim.equipos WHERE grupo_id = pg_temp.demo_id(5, 2)) = 6,
  '16 equipos: 10 en Libre y 6 en Femenil');
SELECT pg_temp.verifica(
  (SELECT count(*) = 16 AND bool_and(n = 12) FROM (SELECT count(*) AS n FROM siglim.registros_jugador
    WHERE temporada_id = pg_temp.demo_id(1, 1) AND estado = 'ACTIVO' GROUP BY equipo_id) x),
  '12 registros ACTIVO por equipo (192)');
SELECT pg_temp.verifica((SELECT count(*) FROM siglim.personas WHERE id::text LIKE '5eed0012-%') = 198
                    AND (SELECT count(*) FROM siglim.personas WHERE id::text LIKE '5eed0012-%'
                          AND (correo IS NOT NULL AND correo NOT LIKE '%@example.com')) = 0,
  '198 personas ficticias, con correo solo @example.com');
SELECT pg_temp.verifica((SELECT count(*) FROM siglim.documentos WHERE registro_id::text LIKE '5eed0013-%' AND estado_validacion = 'APROBADO') = 576
                    AND (SELECT count(*) FROM siglim.consentimientos WHERE id::text LIKE '5eed0015-%') = 192,
  'VAL-001: 3 documentos aprobados y consentimiento por registro');
SELECT pg_temp.verifica((SELECT count(*) FROM siglim.registro_estado_historial WHERE registro_id::text LIKE '5eed0013-%') = 384,
  'Historial del registro sin repetir: alta y validación (2 por registro)');
SELECT pg_temp.verifica(
  (SELECT count(*) FROM siglim.disponibilidad_canchas WHERE cancha_id::text LIKE '5eed0007-%' AND tipo = 'DISPONIBLE')
    = 4 * (SELECT count(*) FROM generate_series(DATE '2026-09-05', DATE '2027-06-27', interval '1 day') d
            WHERE extract(isodow FROM d) IN (6, 7)),
  '4 canchas disponibles cada sábado y domingo de la temporada');
SELECT pg_temp.verifica(
  (SELECT count(*) FROM siglim.arbitros a JOIN siglim.perfiles p ON p.persona_id = a.persona_id
     JOIN siglim.asignaciones_rol ar ON ar.perfil_id = p.id AND ar.activa AND ar.ambito = 'PROPIO'
     JOIN siglim.roles r ON r.id = ar.rol_id AND r.codigo = 'ARBITRO'
    WHERE a.id::text LIKE '5eed0016-%' AND a.estado = 'VALIDADO') = 6
  AND (SELECT count(*) FROM siglim.disponibilidad_arbitral WHERE arbitro_id::text LIKE '5eed0016-%')
    = 6 * (SELECT count(*) FROM generate_series(DATE '2026-09-05', DATE '2027-06-27', interval '1 day') d
            WHERE extract(isodow FROM d) IN (6, 7)),
  '6 árbitros VALIDADO con perfil ARBITRO y disponibilidad sáb/dom');

-- Libre: fase regular completa --------------------------------------------------------------------------
SELECT pg_temp.verifica(
  (SELECT count(*) = 9 AND bool_and(estado_publicacion = 'PUBLICADO' AND enviada_por IS NOT NULL
                                    AND aprobada_por IS NOT NULL AND aprobada_por <> enviada_por)
     FROM siglim.jornadas WHERE grupo_id = pg_temp.demo_id(5, 1)),
  'RF-121: 9 jornadas publicadas, enviadas y aprobadas por perfiles distintos');
SELECT pg_temp.verifica((SELECT count(*) FROM siglim.historial_publicacion WHERE entidad_id::text LIKE '5eed0020-%') = 18,
  'Historial de publicación sin repetir (BORRADOR → REVISION → PUBLICADO)');
SELECT pg_temp.verifica((SELECT count(*) FROM pg_temp.demo_partidos WHERE estado = 'FINALIZADO') = 45
                    AND (SELECT count(*) FROM pg_temp.demo_partidos) = 45,
  '45 partidos de la fase regular, todos FINALIZADO');
SELECT pg_temp.verifica(
  (SELECT count(*) FROM siglim.partido_estado_historial h JOIN pg_temp.demo_partidos p ON p.id = h.partido_id) = 135
  AND (SELECT bool_and(motivo IS NOT NULL) FROM siglim.partido_estado_historial WHERE partido_id::text LIKE '5eed0021-%'),
  'RN-021: 3 transiciones con motivo por partido, sin repetir en la segunda carga');
SELECT pg_temp.verifica(
  (SELECT count(*) FROM siglim.cedulas c JOIN siglim.designaciones d ON d.partido_id = c.partido_id AND d.vigente AND d.funcion = 'CENTRAL'
     JOIN siglim.arbitros a ON a.id = d.arbitro_id JOIN siglim.perfiles pf ON pf.persona_id = a.persona_id AND pf.id = c.aprobada_por
    WHERE c.id::text LIKE '5eed0023-%' AND c.estado = 'APROBADA' AND c.aprobada_por <> c.capturista_id) = 45,
  'RF-123, VAL-021: cada cédula la aprobó su árbitro central, distinto del capturista');
SELECT pg_temp.verifica((SELECT count(*) FROM siglim.cedula_estado_historial WHERE cedula_id::text LIKE '5eed0023-%') = 135,
  'Historial de la cédula sin repetir (EN_CAPTURA → PENDIENTE_VALIDACION → APROBADA)');
SELECT pg_temp.verifica(
  (SELECT count(*) = 45 AND bool_and(r.vigente AND r.version = 1 AND r.origen = 'CEDULA'
                                     AND (r.goles_local, r.goles_visitante) = (c.goles_local, c.goles_visitante))
     FROM siglim.resultados r JOIN siglim.cedulas c ON c.id = r.cedula_id JOIN pg_temp.demo_partidos p ON p.id = r.partido_id),
  'RF-048, RN-024: un resultado oficial por partido (versión 1), igual a su cédula');
SELECT pg_temp.verifica(
  (SELECT count(*) FROM siglim.alineaciones WHERE cedula_id::text LIKE '5eed0023-%') = 45 * 24
  AND (SELECT count(*) FROM siglim.eventos_cedula WHERE cedula_id::text LIKE '5eed0023-%' AND tipo = 'GOL')
      = (SELECT sum(goles_local + goles_visitante) FROM siglim.cedulas WHERE id::text LIKE '5eed0023-%')
  AND (SELECT count(*) FROM siglim.eventos_cedula WHERE cedula_id::text LIKE '5eed0023-%' AND tipo IN ('TARJETA_AMARILLA', 'SUSTITUCION')) = 90,
  'Cédulas con alineación de 24, un evento GOL por gol, una amarilla y un cambio');
SELECT pg_temp.verifica(
  (SELECT string_agg(puntos::text, ',' ORDER BY posicion) FROM siglim.calcular_tabla(pg_temp.demo_id(5, 1)))
    = '25,21,19,18,16,15,9,5,4,0'
  AND (SELECT count(DISTINCT posicion) FROM siglim.calcular_tabla(pg_temp.demo_id(5, 1))) = 10,
  'RN-022: tabla de Libre sin empates (25, 21, 19, 18, 16, 15, 9, 5, 4, 0)');
SELECT pg_temp.verifica(
  (SELECT count(*) FROM pg_temp.demo_partidos p
    WHERE p.estado <> 'CANCELADO'
      AND NOT (p.estado = 'FINALIZADO' AND EXISTS (SELECT 1 FROM siglim.resultados r WHERE r.partido_id = p.id AND r.vigente))) = 0,
  'RF-077: la fase regular terminó (la liguilla se puede generar)');
SELECT pg_temp.verifica((SELECT count(*) FROM siglim.v_publica_resultados WHERE grupo_id = pg_temp.demo_id(5, 1)) = 45
                    AND (SELECT count(*) FROM siglim.v_publica_programacion WHERE grupo_id = pg_temp.demo_id(5, 1)) = 45,
  'RF-083: el portal muestra los 45 resultados y la programación publicada');

-- Femenil: calendario generado, sin programar ----------------------------------------------------------
SELECT pg_temp.verifica(
  (SELECT count(*) FROM siglim.emparejamientos WHERE grupo_id = pg_temp.demo_id(5, 2) AND vigente AND partido_id IS NULL) = 15
  AND (SELECT bool_and(n = 5) FROM (SELECT count(*) AS n FROM siglim.emparejamientos e
         CROSS JOIN LATERAL (VALUES (e.equipo_local_id), (e.equipo_visitante_id)) AS x (equipo)
        WHERE e.grupo_id = pg_temp.demo_id(5, 2) GROUP BY x.equipo) y),
  'DEC-174: 15 emparejamientos de Femenil, 5 por equipo, sin partido');
SELECT pg_temp.verifica(
  (SELECT count(*) FROM siglim.fechas_programacion WHERE temporada_id = pg_temp.demo_id(1, 1)) = 5
  AND (SELECT count(*) FROM siglim.jornadas WHERE grupo_id = pg_temp.demo_id(5, 2)) = 0
  AND (SELECT count(*) FROM siglim.jornadas j JOIN siglim.fechas_programacion f ON f.id = j.fecha_id
        WHERE f.temporada_id = pg_temp.demo_id(1, 1)) = 0,
  'DEC-175: 5 fechas de programación sin jornadas (Femenil sin programar)');
-- La cédula solo se abre con el partido EN_CURSO, que la tarea de inicio alcanza cuando llega su hora
-- (RF-127): la fecha 1 debe tener un sábado (día de Femenil) en o antes del 9-dic-2026, día de la demo.
SELECT pg_temp.verifica(
  (SELECT bool_and(f.dias[i] = DATE '2026-12-05' + (f.numero - 1) * 7 + (i - 1))
     FROM siglim.fechas_programacion f CROSS JOIN generate_series(1, 2) AS i
    WHERE f.temporada_id = pg_temp.demo_id(1, 1) AND cardinality(f.dias) = 2)
  AND EXISTS (SELECT 1 FROM siglim.fechas_programacion f, unnest(f.dias) AS d
               WHERE f.temporada_id = pg_temp.demo_id(1, 1) AND f.numero = 1
                 AND extract(isodow FROM d) = 6 AND d <= DATE '2026-12-09'),
  'RF-127: fechas semanales desde el sábado 5-dic-2026; la fecha 1 se juega antes de la demo');

-- Cuentas ------------------------------------------------------------------------------------------------
SELECT pg_temp.verifica(
  (SELECT count(*) FROM (VALUES ('programador', 'PROGRAMADOR'), ('presidente', 'PRESIDENTE'), ('capturista', 'CAPTURISTA'),
                                ('comision', 'COMISION_ARBITRAJE'), ('camilo', 'DIRECTIVA_CLUB'), ('directiva', 'DIRECTIVA_CLUB')) AS k (alias, rol)
    WHERE (SELECT count(*) FROM siglim.perfiles p WHERE lower(p.correo) = 'lopezmezaleonardo553+' || k.alias || '@gmail.com') = 1
      AND EXISTS (SELECT 1 FROM siglim.perfiles p JOIN siglim.asignaciones_rol a ON a.perfil_id = p.id AND a.activa
                    JOIN siglim.roles r ON r.id = a.rol_id AND r.codigo = k.rol
                   WHERE lower(p.correo) = 'lopezmezaleonardo553+' || k.alias || '@gmail.com')) = 6,
  'Seis cuentas con un solo perfil cada una y su rol activo');
SELECT pg_temp.verifica(
  NOT EXISTS (SELECT 1 FROM siglim.perfiles WHERE id = pg_temp.demo_id(18, 6))
  AND (SELECT count(*) FROM siglim.asignaciones_rol WHERE perfil_id = '9b000000-0000-4000-8000-000000000001'
         AND activa AND club_id = pg_temp.demo_id(9, 2)) = 1,
  'El perfil preexistente de +directiva se reutilizó (Directiva de Los Fresnos)');
SELECT pg_temp.verifica(
  (SELECT usuario_auth_id FROM siglim.perfiles WHERE id = pg_temp.demo_id(18, 1)) = '9c000000-0000-4000-8000-000000000001'
  AND (SELECT usuario_auth_id FROM siglim.perfiles WHERE id = '9b000000-0000-4000-8000-000000000001') = '9c000000-0000-4000-8000-000000000002'
  AND (SELECT count(*) FROM siglim.perfiles WHERE id IN (pg_temp.demo_id(18, 2), pg_temp.demo_id(18, 3), pg_temp.demo_id(18, 4), pg_temp.demo_id(18, 5))
         AND usuario_auth_id IS NULL) = 4,
  'Las cuentas invitadas se enlazaron por correo (sin importar mayúsculas); las demás siguen sin enlazar');
SELECT pg_temp.verifica(
  (SELECT count(*) FROM siglim.auditoria WHERE accion = 'CARGAR_SEMILLA_DEMO') = 1,
  'RF-093: una sola entrada de auditoría de la carga');
