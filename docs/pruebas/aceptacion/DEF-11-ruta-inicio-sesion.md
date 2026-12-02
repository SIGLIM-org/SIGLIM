# Prueba de aceptación · DEF-11 Al iniciar sesión se entra a la última ruta de la cuenta anterior

| Campo | Valor |
| --- | --- |
| Defecto | DEF-11 (SCRUM-522) · M-01 |
| Requisitos | UI-001, VAL-015 |
| Historia relacionada | H-01 Iniciar sesión y ver el panel con mis módulos permitidos; H-14.3 (observación O-2) |
| Decisión | [DEC-275](../../requisitos/decisiones/registro-de-decisiones.md) |
| Rama | `fix/m01-def11-ruta-inicio-sesion` sobre `develop` en `3bcd050` |
| Versión probada | Pendiente |
| Fecha | Pendiente |
| Ejecutó | Pendiente |
| Resultado global | **Pendiente** de la prueba manual |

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

## 2. Entorno previsto

| Componente | Configuración |
| --- | --- |
| Base de datos y autenticación | Proyecto de Supabase **SIGLIM** con las migraciones aplicadas |
| Backend | `./mvnw spring-boot:run` en `http://localhost:8080` con `backend/.env` |
| Frontend | `npm run dev` en `http://localhost:5173` |
| Cuentas | **Comisión de arbitraje** (con acceso a Designaciones) y **Árbitro** |
| Navegador | Chrome, Firefox o Edge actuales, una sola pestaña |

Las cuentas se describen por su rol. Las capturas no muestran tokens, contraseñas ni correos.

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

**Resultado obtenido:**

**Evidencia:** `evidencias/DEF-11/E1-cuenta-distinta-entra-a-app.png`

**Pruebas automáticas relacionadas**

- `RutaRegreso.test.tsx` · «DEF-11: tras cerrar sesión en una ruta interna, otra cuenta entra a /app».

### E-2 · Regreso legítimo a una ruta protegida

**Pasos**

1. Sin sesión, abrir directamente `/app/programacion/designaciones` (con una consulta en la URL si la
   pantalla la usa, por ejemplo la semana elegida).
2. Iniciar sesión con la cuenta de la Comisión de arbitraje.
3. Cerrar sesión e iniciar sesión otra vez, con la misma cuenta u otra.

**Resultado esperado**

- Tras el paso 1 se muestra `/login`.
- Tras el paso 2 se vuelve a `/app/programacion/designaciones` con la misma consulta.
- Tras el paso 3 se entra a `/app`: la ruta de regreso ya se usó.

**Resultado obtenido:**

**Evidencia:** `evidencias/DEF-11/E2-regreso-legitimo.png`

**Pruebas automáticas relacionadas**

- `RutaRegreso.test.tsx` · «H-01.2: sin sesión, vuelve a la ruta protegida una sola vez y conserva
  la consulta».
- `InicioSesion.test.tsx` · «H-01.2: respeta el destino interno que dejó RutaProtegida» e «ignora un
  destino externo y vuelve a /app».
- `autenticacion.test.ts` · «DEF-11: la ruta de regreso solo acepta /app y sus subrutas».

### E-3 · Sesión vencida

**Pasos**

1. Iniciar sesión con la cuenta de la Comisión de arbitraje e ir a
   `/app/programacion/designaciones`.
2. Provocar el fin de la sesión sin pulsar «Cerrar sesión»: cerrar sesión desde otra pestaña del
   mismo navegador o borrar la clave `sb-…-auth-token` del almacenamiento local y volver a enfocar
   la pestaña.
3. En la pestaña original, iniciar sesión con la cuenta de Árbitro.

**Resultado esperado**

- Tras el paso 2 la pestaña va a `/login` sin mostrar datos de `/app`.
- Tras el paso 3 la URL es `/app`, no la ruta de la cuenta anterior.

**Resultado obtenido:**

**Evidencia:** `evidencias/DEF-11/E3-sesion-vencida.png`

**Pruebas automáticas relacionadas**

- `RutaRegreso.test.tsx` · «DEF-11: tras una sesión vencida (SIGNED_OUT) la siguiente cuenta entra
  a /app».
- `RutaProtegida.test.tsx` · pruebas de DEF-02 (redirección por `SIGNED_OUT` y por foco).

## 4. Defectos encontrados

Ninguno anotado.

## 5. Observaciones

- La carrera entre la redirección de `RutaProtegida` y la del botón «Cerrar sesión» depende de la
  prioridad de las transiciones de React en el navegador. En jsdom ambas actualizaciones se aplican
  juntas, así que la prueba automática de E-1 protege el resultado, pero no reproduce la carrera.
  La prueba de E-3 sí reproduce la causa raíz (redirección con ruta de regreso tras `SIGNED_OUT`).
  Por eso E-1 debe ejecutarse a mano.
- Con la sesión vencida por `401 NO_AUTENTICADO` se sigue mostrando «Tu sesión venció», pero al
  volver a entrar se va a `/app` (DEC-275).
