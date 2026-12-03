package com.example.demo.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
@Order(10)
@RequiredArgsConstructor
public class DatabaseRoleInitializer implements CommandLineRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(String... args) {
        try {
            List<String> rolesBase = List.of(
                    "grupo_administrador",
                    "grupo_gerente",
                    "grupo_supervisor",
                    "grupo_empresa",
                    "grupo_postulante"
            );

            for (String rol : rolesBase) {
                try {
                    String sql = "DO $$ BEGIN " +
                            "IF NOT EXISTS (SELECT 1 FROM pg_catalog.pg_roles WHERE rolname = '" + rol + "') THEN " +
                            "  CREATE ROLE " + rol + " NOLOGIN; " +
                            "END IF; " +
                            "END $$;";
                    jdbcTemplate.execute(sql);
                } catch (Exception e) {
                    log.warn("No se pudo verificar/crear el rol {}: {}", rol, e.getMessage());
                }
            }

            List<String> esquemas = List.of("catalogos", "empresas", "ofertas", "postulaciones", "seguridad", "usuarios", "public");
            for (String s : esquemas) {
                try {
                    jdbcTemplate.execute("GRANT USAGE ON SCHEMA " + s + " TO grupo_administrador, grupo_gerente, grupo_supervisor, grupo_empresa, grupo_postulante");
                    jdbcTemplate.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA " + s + " TO grupo_empresa, grupo_postulante");
                    jdbcTemplate.execute("GRANT USAGE, SELECT, UPDATE ON ALL SEQUENCES IN SCHEMA " + s + " TO grupo_empresa, grupo_postulante");
                } catch (Exception ignored) {}
            }
            log.info("Roles base de PostgreSQL verificados correctamente.");
        } catch (Exception e) {
            log.warn("Advertencia en inicialización de roles BD: {}", e.getMessage());
        }
    }
}
