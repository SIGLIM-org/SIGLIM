package mx.tecnm.morelia.siglim.compartido.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.ProblemaHttp;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.json.JsonMapper;

/**
 * Responde {@code 405 METODO_NO_PERMITIDO} (convenciones de API §3.1) a toda petición que no sea
 * {@code GET} en el portal público: el portal es de solo lectura y no hay sesión que valga, así que
 * un {@code 401} («vuelve a iniciar sesión») sería engañoso (DEC-246). Lleva {@code Allow: GET} y,
 * como todo error del portal, {@code Cache-Control: no-store} (DEC-251).
 *
 * <p>Refs: H-19.1, RF-056, VAL-015, DEC-246, DEC-251
 */
final class RechazoEscrituraPortal implements AuthenticationEntryPoint, AccessDeniedHandler {

    static final String DETALLE = "El portal público es de solo lectura.";

    private final JsonMapper json;

    RechazoEscrituraPortal(JsonMapper json) {
        this.json = json;
    }

    @Override
    public void commence(HttpServletRequest peticion, HttpServletResponse respuesta, AuthenticationException causa)
            throws IOException {
        responder(peticion, respuesta);
    }

    @Override
    public void handle(HttpServletRequest peticion, HttpServletResponse respuesta, AccessDeniedException causa)
            throws IOException {
        responder(peticion, respuesta);
    }

    private void responder(HttpServletRequest peticion, HttpServletResponse respuesta) throws IOException {
        ProblemDetail problema = ProblemaHttp.crear(HttpStatus.METHOD_NOT_ALLOWED,
                ErroresTecnicos.METODO_NO_PERMITIDO, "Método no permitido", DETALLE, peticion.getRequestURI());
        respuesta.setStatus(HttpStatus.METHOD_NOT_ALLOWED.value());
        respuesta.setHeader(HttpHeaders.ALLOW, HttpMethod.GET.name());
        respuesta.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        respuesta.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        respuesta.setCharacterEncoding("UTF-8");
        json.writeValue(respuesta.getOutputStream(), ProblemaHttp.comoMapa(problema));
    }
}
