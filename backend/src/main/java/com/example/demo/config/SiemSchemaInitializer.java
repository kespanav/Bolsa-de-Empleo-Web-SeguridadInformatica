package com.example.demo.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;

/** Crea o actualiza las tablas, funciones y triggers del SIEM al arrancar (script idempotente). */
@Slf4j
@Component
@Order(20) // después de DatabaseRoleInitializer, que concede permisos sobre todas las tablas
public class SiemSchemaInitializer implements CommandLineRunner {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    @Value("${siem.schema.auto:true}")
    private boolean automatico;

    public SiemSchemaInitializer(JdbcTemplate jdbc, PlatformTransactionManager tm) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(tm);
    }

    @Override
    public void run(String... args) {
        if (!automatico) return;
        try {
            String sql = new ClassPathResource("db/siem-schema.sql").getContentAsString(StandardCharsets.UTF_8);
            // Todo o nada: si una sentencia falla no queda un esquema a medias.
            tx.executeWithoutResult(s -> jdbc.execute(sql));
            log.info("SIEM: esquema verificado correctamente.");
        } catch (Exception e) {
            log.error("SIEM: no se pudo preparar el esquema. El resto del sistema sigue operando. Causa: {}", e.getMessage());
        }
    }
}
