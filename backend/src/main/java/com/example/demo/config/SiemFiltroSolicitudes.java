package com.example.demo.config;

import com.example.demo.dto.SiemEventoDTO;
import com.example.demo.service.SiemEventoService;
import com.example.demo.service.SiemIpBloqueadaService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Sensor perimetral del SIEM (fuente "Firewall"): corta las IP bloqueadas, detecta patrones de
 * ataque en la URL y registra las respuestas 403.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
@RequiredArgsConstructor
public class SiemFiltroSolicitudes extends OncePerRequestFilter {

    private static final Map<String, Pattern> PATRONES = new LinkedHashMap<>();

    static {
        PATRONES.put("Inyección SQL", Pattern.compile(
                "(\\bunion\\b\\s+(all\\s+)?select\\b|['\"]\\s*(or|and)\\s+['\"\\d]|;\\s*(drop|delete|update|insert)\\s|\\bpg_sleep\\s*\\(|information_schema|'\\s*--)",
                Pattern.CASE_INSENSITIVE));
        PATRONES.put("Cross-site scripting (XSS)", Pattern.compile(
                "(<\\s*script|javascript:|\\bon(error|load|click|mouseover)\\s*=|<\\s*iframe)", Pattern.CASE_INSENSITIVE));
        PATRONES.put("Recorrido de directorios", Pattern.compile(
                "(\\.\\./|\\.\\.\\\\|/etc/passwd|\\bwin\\.ini\\b|/\\.env\\b|/\\.git/)", Pattern.CASE_INSENSITIVE));
    }

    private final SiemEventoService siem;
    private final SiemIpBloqueadaService ips;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        String ip = IpCliente.obtener(request);

        if (ips.estaBloqueada(ip)) {
            siem.registrarLimitado("bloqueada:" + ip, 5, base(ip, "CONEXION_BLOQUEADA", "Conexión bloqueada")
                    .resultado("Bloqueado").detalle(request.getMethod() + " " + request.getRequestURI()).build());
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"error\":\"Tu dirección IP fue bloqueada por seguridad. Contacta al administrador.\"}");
            return;
        }

        String ataque = detectarAtaque(request);
        if (ataque != null) {
            siem.registrarLimitado("ataque:" + ip, 20, base(ip, SiemEventoDTO.PATRON_ATAQUE, ataque)
                    .resultado("Detectado").detalle(request.getMethod() + " " + decodificar(rutaCompleta(request))).build());
        }

        chain.doFilter(request, response);

        String ruta = request.getRequestURI();
        if (response.getStatus() == HttpServletResponse.SC_FORBIDDEN && !ruta.startsWith("/api/auth/")) {
            siem.registrarLimitado("denegado:" + ip, 40,
                    siem.desde(request, SiemEventoDTO.FIREWALL, SiemEventoDTO.ACCESO_DENEGADO, "Acceso denegado")
                            .resultado("Denegado").detalle(request.getMethod() + " " + ruta).build());
        }
    }

    private static SiemEventoDTO.SiemEventoDTOBuilder base(String ip, String codigo, String accion) {
        return SiemEventoDTO.builder().fuente(SiemEventoDTO.FIREWALL).codigo(codigo).accion(accion)
                .host(SiemEventoService.HOST).ip(ip).ubicacion(IpCliente.ubicacion(ip));
    }

    private static String rutaCompleta(HttpServletRequest r) {
        return r.getQueryString() == null ? r.getRequestURI() : r.getRequestURI() + "?" + r.getQueryString();
    }

    private static String detectarAtaque(HttpServletRequest request) {
        String url = decodificar(rutaCompleta(request));
        for (Map.Entry<String, Pattern> p : PATRONES.entrySet()) {
            if (p.getValue().matcher(url).find()) return p.getKey();
        }
        return null;
    }

    /** Decodifica dos veces para descubrir la doble codificación. */
    private static String decodificar(String s) {
        try {
            String una = URLDecoder.decode(s, StandardCharsets.UTF_8);
            return una.contains("%") ? URLDecoder.decode(una, StandardCharsets.UTF_8) : una;
        } catch (IllegalArgumentException ex) {
            return s;
        }
    }
}
