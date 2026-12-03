package com.example.demo.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfigurationSource;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final CorsConfigurationSource corsConfigurationSource;

    // 1. Definimos el codificador de contraseñas (BCrypt)
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .csrf(csrf -> csrf.disable())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // Auditoría y SIEM: solo Administrador o roles con el módulo de auditorías (USERS).
                        .requestMatchers(HttpMethod.GET, "/api/auditorias/usuarios")
                                .hasAnyAuthority("ROLE_ADMINISTRADOR", "PERM_USERS", "PERM_REPORTES", "PERM_ROLES_BD")
                        .requestMatchers("/api/siem/**", "/api/auditorias/**", "/api/auditoria/**", "/auditoria/**")
                                .hasAnyAuthority("ROLE_ADMINISTRADOR", "PERM_USERS")
                        // Respaldos: mismo permiso que la pantalla Configuración del Sistema.
                        // La recuperación de emergencia borra y recrea la base: solo Administrador.
                        .requestMatchers("/api/seguridad/restaurar", "/api/seguridad/backups-disponibles")
                                .hasAuthority("ROLE_ADMINISTRADOR")
                        .requestMatchers("/api/seguridad/**")
                                .hasAnyAuthority("ROLE_ADMINISTRADOR", "PERM_CONFIG_SISTEMA")
                        // Login usa sesión + switch de BD, no JWT en /api/auth/login.
                        // Sin token, cualquier ruta fuera de esta lista responde 403.
                        .requestMatchers(
                                "/api/**",
                                "/ws-notificaciones/**"
                        ).permitAll()
                        .anyRequest().permitAll()
                );
        return http.build();
    }

}