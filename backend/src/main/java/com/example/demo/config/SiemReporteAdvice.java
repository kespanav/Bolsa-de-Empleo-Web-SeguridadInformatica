package com.example.demo.config;

import com.example.demo.dto.SiemEventoDTO;
import com.example.demo.service.SiemEventoService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.util.Collection;

/**
 * Sensor de reportes: los módulos de reportes entregan la lista completa al navegador (que la
 * convierte a PDF o Excel), por eso la cantidad de registros se mide al salir del backend.
 */
@ControllerAdvice
@RequiredArgsConstructor
public class SiemReporteAdvice implements ResponseBodyAdvice<Object> {

    private final SiemEventoService siem;

    @Override
    public boolean supports(MethodParameter tipo, Class<? extends HttpMessageConverter<?>> conversor) {
        return tipo.getContainingClass().getSimpleName().startsWith("Reporte");
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter tipo, MediaType media,
                                  Class<? extends HttpMessageConverter<?>> conversor,
                                  ServerHttpRequest request, ServerHttpResponse response) {
        if (body instanceof Collection<?> lista && request instanceof ServletServerHttpRequest sr) {
            String ruta = sr.getServletRequest().getRequestURI();
            siem.registrar(siem.desde(sr.getServletRequest(), SiemEventoDTO.PORTAL, SiemEventoDTO.EXPORTACION, "Generación de reporte")
                    .detalle(lista.size() + " registros: " + ruta).cantidad(lista.size())
                    .datosPersonales(ruta.contains("postulacion") || ruta.contains("usuario")).build());
        }
        return body;
    }
}
