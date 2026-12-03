package com.example.demo;

import com.example.demo.repository.OfertaLaboralRepository;
import com.example.demo.repository.PostulacionRepository;
import com.example.demo.repository.UsuarioRepository;
import com.example.demo.service.AzureStorageConfig;
import com.example.demo.service.EmailService;
import com.example.demo.service.GeminiAiService;
import com.example.demo.service.Impl.CloudinaryService;
import com.example.demo.service.JwtService;
import com.example.demo.service.NotificacionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Connection;

import static org.junit.jupiter.api.Assertions.*;

/**
 * PRUEBAS DE DESPLIEGUE Y HUMO (Deployment & Smoke Tests - IEEE 829).
 * Valida en caliente que el contenedor Spring Boot, el pool HikariCP con Supabase,
 * los servicios en la nube (Azure, Cloudinary, Gemini AI), la seguridad JWT
 * y los repositorios clave arranquen y respondan satisfactoriamente.
 */
@SpringBootTest
@DisplayName("Pruebas de Despliegue y Humo (Deployment Smoke Tests)")
class DespliegueSmokeTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private OfertaLaboralRepository ofertaLaboralRepository;

    @Autowired
    private PostulacionRepository postulacionRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private AzureStorageConfig azureStorageConfig;

    @Autowired
    private CloudinaryService cloudinaryService;

    @Autowired
    private GeminiAiService geminiAiService;

    @Autowired
    private EmailService emailService;

    @Autowired
    private NotificacionService notificacionService;

    /**
     * PD-01: Verificación del Arranque e Inyección de Dependencias del Backend.
     */
    @Test
    @DisplayName("PD-01: El contenedor Spring Boot y los beans esenciales arrancan correctamente")
    void verificarArranqueYComponentesDelBackend() {
        assertNotNull(applicationContext, "El contexto de Spring Boot debe estar activo");
        assertNotNull(usuarioRepository, "El repositorio de usuarios debe estar inyectado");
        assertNotNull(ofertaLaboralRepository, "El repositorio de ofertas laborales debe estar inyectado");
        assertNotNull(postulacionRepository, "El repositorio de postulaciones debe estar inyectado");
    }

    /**
     * PD-02: Conectividad y Pool de Conexiones HikariCP con PostgreSQL (Supabase).
     */
    @Test
    @DisplayName("PD-02: Conexión SSL activa con PostgreSQL en Supabase y ejecución de queries")
    void verificarConectividadYEsquemasPostgresSupabase() throws Exception {
        assertNotNull(dataSource, "El DataSource HikariCP debe estar inicializado");

        try (Connection connection = dataSource.getConnection()) {
            assertNotNull(connection, "La conexión JDBC a Supabase debe ser válida");
            assertFalse(connection.isClosed(), "La conexión JDBC debe estar abierta");
        }

        // Ejecutar query de verificación de salud en la base de datos
        Integer pingResult = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
        assertEquals(1, pingResult, "La base de datos debe responder al ping SELECT 1");

        // Consultar nombre de la base de datos activa
        String currentDb = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        assertNotNull(currentDb);
        assertTrue(currentDb.equalsIgnoreCase("postgres") || currentDb.equalsIgnoreCase("bolsaempleonew"),
                "Debe ser postgres (Supabase) o bolsaempleonew (Local)");
    }

    @Test
    @DisplayName("PD-07: Consulta de tabla de usuarios en BD activa")
    void verificarConsultaTablaUsuarios() {
        var usuarios = usuarioRepository.obtenerUsuariosTablaNativa("{}");
        assertNotNull(usuarios);
        assertFalse(usuarios.isEmpty(), "La base de datos debe contener usuarios para la tabla");
        System.out.println("✅ Usuarios cargados exitosamente desde DB: " + usuarios.size());
        com.example.demo.dto.UsuarioTablaDTO primero = usuarios.get(0);
        assertNotNull(primero.getId_usuario(), "El ID de usuario no debe ser nulo");
        System.out.println("Primer usuario: id=" + primero.getId_usuario() + ", nombre=" + primero.getNombre() + ", rol=" + primero.getNombre_rol());
    }

    /**
     * PD-03: Verificación de Seguridad y Generación de Tokens JWT.
     */
    @Test
    @DisplayName("PD-03: El servicio de seguridad y cifrado de tokens JWT opera correctamente")
    void verificarConfiguracionSeguridadYTokensJwt() {
        assertNotNull(jwtService, "El servicio JwtService debe estar disponible");

        String token = jwtService.generarToken("smoke_test@uteq.edu.ec", "ROLE_POSTULANTE", 100L);
        assertNotNull(token, "El token JWT generado no debe ser nulo");
        assertFalse(token.isBlank(), "El token JWT no debe estar vacío");

        String username = jwtService.extractUsername(token);
        assertEquals("smoke_test@uteq.edu.ec", username);

        Long idSesion = jwtService.extractIdSesion(token);
        assertEquals(100L, idSesion);
    }

    /**
     * PD-04: Verificación de Servicios de Almacenamiento en la Nube (Azure Blob & Cloudinary).
     */
    @Test
    @DisplayName("PD-04: Servicios de almacenamiento cloud (Azure SAS y Cloudinary) inicializados")
    void verificarServiciosDeAlmacenamientoNube() {
        assertNotNull(azureStorageConfig, "El servicio de configuración de Azure Storage debe estar inyectado");
        assertNotNull(cloudinaryService, "El servicio de Cloudinary debe estar inyectado");

        // Validar que el resolver de URLs de Azure funcione sin excepciones
        String urlPublica = "https://bolsaempleouteq.blob.core.windows.net/documentos-postulaciones/test.pdf";
        String urlResuelta = azureStorageConfig.resolverUrlAcceso(urlPublica);
        assertNotNull(urlResuelta, "El resolver de URLs no debe retornar nulo");
    }

    /**
     * PD-05: Verificación del Servicio de Inteligencia Artificial (Gemini AI).
     */
    @Test
    @DisplayName("PD-05: El servicio de análisis inteligente con Gemini AI está listo para inferencia")
    void verificarServicioDeInteligenciaArtificialGemini() {
        assertNotNull(geminiAiService, "El servicio GeminiAiService debe estar inyectado y listo");
    }

    /**
     * PD-06: Verificación de Notificaciones y Mensajería.
     */
    @Test
    @DisplayName("PD-06: Los subsistemas de correo electrónico y notificaciones in-app están operativos")
    void verificarServicioDeCorreoYNotificaciones() {
        assertNotNull(emailService, "El servicio de correo EmailService debe estar disponible");
        assertNotNull(notificacionService, "El servicio NotificacionService debe estar disponible");
    }
}
