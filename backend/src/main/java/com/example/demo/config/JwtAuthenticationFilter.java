package com.example.demo.config;

import com.example.demo.repository.SesionRepository;
import com.example.demo.dto.SiemEventoDTO;
import com.example.demo.service.JwtService;
import com.example.demo.service.SiemEventoService;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.SignatureException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Set<String> RUTAS_EMERGENCIA =
            Set.of("/api/seguridad/restaurar", "/api/seguridad/backups-disponibles");

    private final JwtService jwtService;
    private final SesionRepository sesionRepository;
    private final UserDetailsService userDetailsService;
    private final SiemEventoService siem;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        final String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String jwt = authHeader.substring(7);

        try {
            Long idSesionToken = jwtService.extractIdSesion(jwt);
            if (idSesionToken != null) {
                var sesionOpt = sesionRepository.findById(idSesionToken);
                if (sesionOpt.isEmpty() || !"ACTIVA".equalsIgnoreCase(sesionOpt.get().getAccion())) {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"error\": \"Sesion finalizada por el administrador\"}");
                    return;
                }
            }
        } catch (DataAccessException | TransactionException e) {
            // Sin base de datos no se puede revisar la sesión. La firma y el vencimiento del token ya se
            // verificaron: solo se admite al Administrador y solo para recuperar la base.
            if (RUTAS_EMERGENCIA.contains(request.getRequestURI())
                    && "ADMINISTRADOR".equalsIgnoreCase(jwtService.extractRol(jwt))) {
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                        jwtService.extractUsername(jwt), null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"))));
                filterChain.doFilter(request, response);
                return;
            }
            // El frontend reconoce el nombre de la excepción y abre el modo de recuperación.
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\": \"Base de datos no disponible (" + e.getClass().getSimpleName() + ")\"}");
            return;
        } catch (Exception e) {
            // Un token vencido es normal; uno alterado es un intento de suplantación.
            if (e instanceof SignatureException || e instanceof MalformedJwtException || e instanceof UnsupportedJwtException) {
                siem.registrarLimitado("token:" + IpCliente.obtener(request), 10,
                        siem.desde(request, SiemEventoDTO.AUTENTICACION, SiemEventoDTO.TOKEN_INVALIDO, "Token inválido")
                                .resultado("Denegado").detalle(request.getMethod() + " " + request.getRequestURI()).build());
            }
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\": \"Token invalido o expirado\"}");
            return;
        }

        String userEmail = jwtService.extractUsername(jwt);

        if (userEmail != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            UserDetails userDetails = this.userDetailsService.loadUserByUsername(userEmail);

            if (!userDetails.isEnabled()) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json");
                response.getWriter().write("{\"error\": \"Cuenta suspendida\"}");
                return;
            }

            if (jwtService.isTokenValid(jwt, userDetails)) {
                request.setAttribute("siem.cuenta", userEmail);
                UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                        userDetails,
                        null,
                        userDetails.getAuthorities()
                );
                authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authToken);
            }
        }

        filterChain.doFilter(request, response);
    }
}
