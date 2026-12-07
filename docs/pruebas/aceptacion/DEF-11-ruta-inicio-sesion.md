# Prueba de aceptación · DEF-11 Al iniciar sesión se entra a la última ruta de la cuenta anterior

| Campo | Valor |
| --- | --- |
| Defecto | DEF-11 (SCRUM-522) · M-01 |
| Requisitos | UI-001, VAL-015 |
| Historia relacionada | H-01 Iniciar sesión y ver el panel con mis módulos permitidos; H-14.3 (observación O-2) |
| Decisión | [DEC-275](../../requisitos/decisiones/registro-de-decisiones.md) |
| Rama | `fix/m01-def11-ruta-inicio-sesion` sobre `develop` en `6f9cc05` |
| Versión probada | `5528a27` (fix(m01): llevar a /app a la cuenta que entra tras cerrar otra sesión) |
| Fecha | 1 de diciembre de 2026, 21:42 a 21:47 |
| Ejecutó | López Meza Leonardo (inicio de sesión de las cuentas) con Claude in Chrome (navegación, comprobaciones y capturas) |
| Resultado global | **Aprobado**: 3 de 3 escenarios, sin defectos |

## 1. Alcance

Comprobar que, al iniciar sesión, una cuenta entra a `/app` y no a la última pantalla de la cuenta
anterior de la misma pestaña, y que el regreso legítimo a una ruta protegida abierta sin sesión
sigue funcionando una sola vez.

**Causa.** `supabase.auth.signOut()` emite `SIGNED_OUT` antes de resolverse. `RutaProtegida` lo
escucha (DEF-02) y redirigía a `/login` con `state.desde` = ruta actual. Como `RouterProvider` usa
transiciones, esa redirección urgente ganaba a la navegación del botón «Cerrar sesión» (que va sin
ruta de regreso), y la entrada `/login` de la pestaña quedaba con la ruta de la cuenta anterior.

**Corrección (DEC-275).**

1. `RutaProtegida` solo registra `desde` (ruta y query string) cuando se abrió una ruta protegida
   sin sesión; tras `SIGNED_OUT` o la comprobación por foco redirige sin ella.
2. La sesión vencida (`401 NO_AUTENTICADO` en `ProveedorSesionActual`) muestra el aviso, pero ya no
   guarda ruta de regreso.
3. `destinoSeguro` solo acepta `/app` o una subruta; cualquier otro valor lleva a `/app`.
4. La ruta de regreso se usa una sola vez: el inicio de sesión navega con `replace`.

## 2. Entorno

| Componente | Configuración |
| --- | --- |
| Base de datos y autenticación | Proyecto de Supabase **SIGLIM** compartido, con las migraciones de `develop` aplicadas |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080` con `backend/.env` |
| Frontend | `npm run dev` en `http://localhost:5173`, rama `fix/m01-def11-ruta-inicio-sesion` |
| Cuentas | «Comision Arbitraje» (Comisión de Arbitraje · Liga) y «Árbitro de prueba» (Árbitro · Propio) |
| Navegador | Chrome con la extensión Claude in Chrome, **una sola pestaña** para los tres escenarios |

Las cuentas se describen por su rol. Las capturas no muestran tokens, contraseñas ni correos. El
recuadro oscuro de la esquina inferior izquierda de algunas capturas se agregó en la página durante
la prueba para dejar constancia de la URL y de `history.state.usr` (donde React Router guarda
`state.desde`); no es parte de SIGLIM.

## 3. Escenarios

### E-1 · Cuenta distinta en la misma pestaña

**Pasos**

1. Iniciar sesión con la cuenta de la Comisión de arbitraje.
2. Ir a `/app/programacion/designaciones`.
3. Pulsar «Cerrar sesión» en la barra superior.
4. En la misma pestaña, iniciar sesión con la cuenta de Árbitro.

**Resultado esperado**

- Tras el paso 3 se muestra `/login` sin aviso de sesión vencida.
- Tras el paso 4 la URL es `/app` (panel de inicio), no `/app/programacion/designaciones`.

**Resultado obtenido:** ✅ Aprobado.

- Paso 2: «Designación de árbitros» con la semana 30 nov – 6 dic 2026 y la Comisión en la barra superior.
- Paso 3: la pestaña quedó en `/login`, sin el aviso «Tu sesión venció», con `history.state.usr = null`
  (sin ruta de regreso).
- Paso 4: «Árbitro de prueba» entró a `/app` («Inicio», menú con «Mis designaciones» y «Partidos»).

**Evidencia:**

- `evidencias/DEF-11/E1-1-comision-en-designaciones.png`
- `evidencias/DEF-11/E1-2-login-tras-cerrar-sesion.png`
- `evidencias/DEF-11/E1-3-arbitro-entra-a-app.png`

**Pruebas automáticas relacionadas**

- `RutaRegreso.test.tsx` · «DEF-11: tras cerrar sesión en una ruta interna, otra cuenta entra a /app».

### E-2 · Regreso legítimo a una ruta protegida

**Pasos**

1. Sin sesión, abrir directamente `/app/programacion/designaciones?vista=historial` (la consulta
   selecciona la pestaña «Historial por árbitro», B-10.2).
2. Iniciar sesión con la cuenta de la Comisión de arbitraje.
3. Cerrar sesión e iniciar sesión otra vez, con la cuenta de Árbitro.

**Resultado esperado**

- Tras el paso 1 se muestra `/login`.
- Tras el paso 2 se vuelve a `/app/programacion/designaciones?vista=historial`, con la consulta.
- Tras el paso 3 se entra a `/app`: la ruta de regreso ya se usó.

**Resultado obtenido:** ✅ Aprobado.

- Paso 1: redirigió a `/login` con `history.state.usr = {"desde":"/app/programacion/designaciones?vista=historial"}`.
- Paso 2: la Comisión volvió a `/app/programacion/designaciones?vista=historial`, con «Historial por
  árbitro» seleccionada.
- Paso 3: tras «Cerrar sesión», `/login` quedó con `history.state.usr = null`, y el Árbitro entró a `/app`.

**Evidencia:**

- `evidencias/DEF-11/E2-1-sin-sesion-guarda-ruta.png`
- `evidencias/DEF-11/E2-2-regreso-con-consulta.png`
- `evidencias/DEF-11/E2-3-segundo-inicio-a-app.png`

**Pruebas automáticas relacionadas**

- `RutaRegreso.test.tsx` · «H-01.2: sin sesión, vuelve a la ruta protegida una sola vez y conserva
  la consulta».
- `InicioSesion.test.tsx` · «H-01.2: respeta el destino interno que dejó RutaProtegida» e «ignora un
  destino externo y vuelve a /app».
- `autenticacion.test.ts` · «DEF-11: la ruta de regreso solo acepta /app y sus subrutas».

### E-3 · Sesión vencida

**Pasos**

1. Con la sesión del Árbitro, ir a «Mis designaciones» (`/app/mis-designaciones`).
2. Provocar el fin de la sesión sin pulsar «Cerrar sesión»: borrar la clave `sb-…-auth-token` del
   almacenamiento local y hacer que la pestaña recupere el foco.
3. En la misma pestaña, iniciar sesión con la cuenta de la Comisión de arbitraje.

**Resultado esperado**

- Tras el paso 2 la pestaña va a `/login` sin mostrar datos de `/app` y sin ruta de regreso.
- Tras el paso 3 la URL es `/app`, no la ruta de la cuenta anterior.

**Resultado obtenido:** ✅ Aprobado.

- Paso 1: «Mis designaciones» con un partido del sábado 5 de diciembre como central.
- Paso 2: la comprobación al recuperar el foco (DEF-02) llevó la pestaña a `/login` con
  `history.state.usr = null`, sin datos de la aplicación interna.
- Paso 3: la Comisión entró a `/app` y no a `/app/mis-designaciones`.

**Evidencia:**

- `evidencias/DEF-11/E3-1-arbitro-en-mis-designaciones.png`
- `evidencias/DEF-11/E3-2-sesion-terminada-sin-ruta.png`
- `evidencias/DEF-11/E3-3-comision-entra-a-app.png`

**Pruebas automáticas relacionadas**

- `RutaRegreso.test.tsx` · «DEF-11: tras una sesión vencida (SIGNED_OUT) la siguiente cuenta entra
  a /app».
- `RutaProtegida.test.tsx` · pruebas de DEF-02 (redirección por `SIGNED_OUT` y por foco).

## 4. Defectos encontrados

Ninguno.

## 5. Observaciones

- La carrera entre la redirección de `RutaProtegida` y la del botón «Cerrar sesión» depende de la
  prioridad de las transiciones de React en el navegador. En jsdom ambas actualizaciones se aplican
  juntas, así que la prueba automática de E-1 protege el resultado, pero no reproduce la carrera.
  La prueba de E-3 sí reproduce la causa raíz (redirección con ruta de regreso tras `SIGNED_OUT`).
  Por eso E-1 se ejecutó a mano y quedó aprobado.
- Con la sesión vencida por `401 NO_AUTENTICADO` se sigue mostrando «Tu sesión venció», pero al
  volver a entrar se va a `/app` (DEC-275). Ese camino no se ejecutó a mano: en E-3 la sesión
  terminó por la comprobación de foco y no por un 401 del backend.
- Verificación automática de la versión probada (`frontend/`): lint sin avisos, 1171 pruebas en
  118 archivos en verde y build de producción correcto.
