package com.example.demo.service;

import com.example.demo.config.IpCliente;
import com.example.demo.dto.SiemEventoDTO;
import com.example.demo.model.Usuario;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Punto único de entrada de eventos al SIEM. Nunca lanza excepciones: si el registro falla,
 * la operación del negocio (un login, una exportación...) continúa normalmente.
 */
@Service
@Slf4j
public class SiemEventoService {

    public static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    public static final String HOST = "SRV-BOLSA";
    private static final Set<String> ESTADOS_DESHABILITADOS =
            Set.of("inactivo", "bloqueado", "suspendido", "deshabilitado", "rechazado");
    private static final Set<String> ROLES_SIN_PRIVILEGIO = Set.of("POSTULANTE", "EMPRESA", "USER");

    private static final String SQL_INSERT = """
            INSERT INTO seguridad.siem_evento (fecha_hora, id_fuente, codigo, host, accion, resultado, detalle, cuenta,
                cuenta_afectada, rol, ip, ubicacion, dominio, cantidad, privilegiada, deshabilitada, cuenta_servicio,
                datos_personales, malicioso, grupo, procesado, id_usuario, id_sesion, id_turno)
            VALUES (?, (SELECT id_fuente FROM seguridad.siem_fuente WHERE codigo = ?), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
                    ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            RETURNING id_evento
            """;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate txNueva;
    private final Cache<String, AtomicInteger> limite = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(1)).maximumSize(10_000).build();

    public SiemEventoService(JdbcTemplate jdbc, PlatformTransactionManager tm) {
        this.jdbc = jdbc;
        this.txNueva = new TransactionTemplate(tm);
        this.txNueva.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public static LocalDateTime ahora() {
        return LocalDateTime.now(ZONA).withNano(0);
    }

    public static boolean estadoDeshabilitado(String estado) {
        return estado != null && ESTADOS_DESHABILITADOS.contains(estado.trim().toLowerCase());
    }

    /** Estados en los que ninguna cuenta puede operar, sea cual sea su rol. */
    public static boolean cuentaSuspendida(String estado) {
        return estadoDeshabilitado(estado) && !"rechazado".equalsIgnoreCase(estado.trim());
    }

    public static boolean rolPrivilegiado(String rol) {
        return rol != null && !rol.isBlank() && !ROLES_SIN_PRIVILEGIO.contains(rol.trim().toUpperCase());
    }

    /** Inserta el evento en una transacción propia; devuelve null si no se pudo registrar. */
    public Long registrar(SiemEventoDTO e) {
        try {
            return txNueva.execute(s -> insertar(e));
        } catch (Exception ex) {
            log.warn("SIEM: no se pudo registrar el evento '{}': {}", e.getAccion(), ex.getMessage());
            return null;
        }
    }

    /** Igual que registrar, pero como máximo {@code max} eventos por minuto para la misma clave. */
    public void registrarLimitado(String clave, int max, SiemEventoDTO e) {
        AtomicInteger n = limite.get(clave, k -> new AtomicInteger());
        if (n.incrementAndGet() <= max) registrar(e);
    }

    /** Inserción sin control de errores: la usa la simulación dentro de su propia transacción. */
    Long insertar(SiemEventoDTO e) {
        if (e.getFechaHora() == null) e.setFechaHora(ahora());
        Long id = jdbc.queryForObject(SQL_INSERT, Long.class,
                e.getFechaHora(), e.getFuente(), e.getCodigo(), corta(e.getHost(), 60), corta(e.getAccion(), 120),
                e.getResultado(), corta(e.getDetalle(), 1000), corta(e.getCuenta(), 150), corta(e.getCuentaAfectada(), 150),
                corta(e.getRol(), 80), corta(e.getIp(), 45), corta(e.getUbicacion(), 60), corta(e.getDominio(), 150),
                e.getCantidad(), e.isPrivilegiada(), e.isDeshabilitada(), e.isCuentaServicio(), e.isDatosPersonales(),
                e.isMalicioso(), e.getGrupo(), e.isProcesado(), e.getIdUsuario(), e.getIdSesion(), e.getIdTurno());
        e.setIdEvento(id);
        return id;
    }

    // ------------------------------------------------------------------
    // Constructores de eventos
    // ------------------------------------------------------------------

    /** Evento base con la IP y la cuenta autenticada de la petición. */
    public SiemEventoDTO.SiemEventoDTOBuilder desde(HttpServletRequest request, String fuente, String codigo, String accion) {
        String ip = request != null ? IpCliente.obtener(request) : null;
        String cuenta = cuentaActual(request);
        SiemEventoDTO.SiemEventoDTOBuilder b = SiemEventoDTO.builder()
                .fuente(fuente).codigo(codigo).accion(accion).host(HOST)
                .resultado(SiemEventoDTO.EXITOSO).ip(ip).ubicacion(IpCliente.ubicacion(ip))
                .cuenta(cuenta).dominio(dominioDe(cuenta));
        completarUsuario(b, cuenta);
        return b;
    }

    public void login(HttpServletRequest request, String correo, Usuario usuario, boolean exito, Long idSesion, String detalle) {
        String ip = IpCliente.obtener(request);
        String rol = usuario != null && usuario.getRol() != null ? usuario.getRol().getNombreRol() : null;
        registrar(SiemEventoDTO.builder()
                .fuente(SiemEventoDTO.AUTENTICACION).codigo(SiemEventoDTO.LOGIN).accion("Inicio de sesión")
                .resultado(exito ? SiemEventoDTO.EXITOSO : SiemEventoDTO.FALLIDO)
                .host(HOST).cuenta(minuscula(correo)).dominio(dominioDe(correo)).detalle(detalle)
                .ip(ip).ubicacion(IpCliente.ubicacion(ip)).rol(rol).privilegiada(rolPrivilegiado(rol))
                .idUsuario(usuario != null ? usuario.getIdUsuario() : null).idSesion(idSesion).build());
    }

    public void accesoDeshabilitado(HttpServletRequest request, Usuario usuario) {
        String ip = IpCliente.obtener(request);
        String rol = usuario.getRol() != null ? usuario.getRol().getNombreRol() : null;
        registrar(SiemEventoDTO.builder()
                .fuente(SiemEventoDTO.AUTENTICACION).codigo(SiemEventoDTO.ACCESO_DESHABILITADO).accion("Intento de acceso")
                .resultado(SiemEventoDTO.FALLIDO).detalle("Cuenta en estado " + usuario.getEstadoValidacion())
                .host(HOST).cuenta(minuscula(usuario.getCorreo())).dominio(dominioDe(usuario.getCorreo()))
                .ip(ip).ubicacion(IpCliente.ubicacion(ip)).rol(rol).deshabilitada(true)
                .idUsuario(usuario.getIdUsuario()).build());
    }

    public void exportacion(HttpServletRequest request, String detalle, int cantidad, boolean datosPersonales) {
        registrar(desde(request, SiemEventoDTO.PORTAL, SiemEventoDTO.EXPORTACION, "Exportación de registros")
                .detalle(cantidad + " registros: " + detalle).cantidad(cantidad).datosPersonales(datosPersonales).build());
    }

    private void completarUsuario(SiemEventoDTO.SiemEventoDTOBuilder b, String correo) {
        if (correo == null || correo.isBlank()) return;
        try {
            jdbc.query("""
                    SELECT u.id_usuario, r.nombre_rol FROM usuarios.usuario u
                    LEFT JOIN usuarios.roles r ON r.id_rol = u.id_rol WHERE lower(u.correo) = lower(?)
                    """, rs -> {
                b.idUsuario(rs.getLong(1)).rol(rs.getString(2)).privilegiada(rolPrivilegiado(rs.getString(2)));
            }, correo);
        } catch (Exception ex) {
            log.debug("SIEM: cuenta no resuelta: {}", ex.getMessage());
        }
    }

    /** La cuenta autenticada; fuera de la cadena de seguridad se usa la que dejó JwtAuthenticationFilter. */
    public static String cuentaActual(HttpServletRequest request) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.isAuthenticated() && !"anonymousUser".equals(a.getName())) return a.getName();
        Object attr = request != null ? request.getAttribute("siem.cuenta") : null;
        return attr != null ? attr.toString() : null;
    }

    public static String dominioDe(String correo) {
        if (correo == null) return null;
        int i = correo.lastIndexOf('@');
        return i > 0 && i < correo.length() - 1 ? correo.substring(i + 1).toLowerCase() : null;
    }

    private static String minuscula(String s) {
        return s == null ? null : s.trim().toLowerCase();
    }

    private static String corta(String s, int max) {
        if (s == null) return null;
        String limpio = s.replace("\u0000", "");
        return limpio.length() <= max ? limpio : limpio.substring(0, max);
    }
}
