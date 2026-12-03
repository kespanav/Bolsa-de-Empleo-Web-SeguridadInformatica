package com.example.demo.service;

import com.example.demo.dto.SiemEventoDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Motor de correlación: evalúa cada evento con las reglas activas y levanta alertas.
 * El mismo motor sirve para los eventos reales (id_turno NULL) y para la simulación de clase.
 */
@Service
@Slf4j
public class SiemMotorService {

    public record Regla(int id, String codigo, String nombre, String severidad, boolean activa,
                        Integer umbral, int ventana, boolean excepcion) {
    }

    private record Aviso(String regla, String severidad, String entidad, long idAlerta) {
    }

    private static final Set<String> UBICACIONES_HABITUALES = Set.of("Campus", "Ecuador", "Red local");
    private static final int MINUTOS_AGRUPAR = 10;

    private static final RowMapper<SiemEventoDTO> MAPA_EVENTO = (rs, i) -> SiemEventoDTO.builder()
            .idEvento(rs.getLong("id_evento")).fechaHora(rs.getTimestamp("fecha_hora").toLocalDateTime())
            .codigo(rs.getString("codigo")).accion(rs.getString("accion")).resultado(rs.getString("resultado"))
            .detalle(rs.getString("detalle")).cuenta(rs.getString("cuenta")).cuentaAfectada(rs.getString("cuenta_afectada"))
            .rol(rs.getString("rol")).ip(rs.getString("ip")).ubicacion(rs.getString("ubicacion"))
            .dominio(rs.getString("dominio")).cantidad((Integer) rs.getObject("cantidad"))
            .privilegiada(rs.getBoolean("privilegiada")).deshabilitada(rs.getBoolean("deshabilitada"))
            .cuentaServicio(rs.getBoolean("cuenta_servicio")).idUsuario((Long) rs.getObject("id_usuario"))
            .idTurno((Long) rs.getObject("id_turno")).build();

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final NotificacionService notificaciones;

    public SiemMotorService(JdbcTemplate jdbc, PlatformTransactionManager tm, NotificacionService notificaciones) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(tm);
        this.notificaciones = notificaciones;
    }

    // ------------------------------------------------------------------
    // Ciclo en vivo
    // ------------------------------------------------------------------

    /** Procesa los eventos reales pendientes (los del backend y los que insertan los triggers). */
    @Scheduled(fixedDelay = 2000, initialDelay = 8000)
    public void procesarPendientes() {
        List<SiemEventoDTO> pendientes;
        Map<String, Regla> reglas;
        try {
            pendientes = jdbc.query("""
                    SELECT * FROM seguridad.siem_evento
                    WHERE NOT procesado AND id_turno IS NULL ORDER BY id_evento LIMIT 300
                    """, MAPA_EVENTO);
            if (pendientes.isEmpty()) return;
            reglas = reglas(null);
        } catch (Exception ex) {
            log.debug("SIEM: motor en espera: {}", ex.getMessage());
            return;
        }

        for (SiemEventoDTO e : pendientes) {
            List<Aviso> avisos = new ArrayList<>();
            try {
                tx.executeWithoutResult(s -> {
                    correlacionar(e, reglas, SiemEventoService.ahora(), avisos);
                    jdbc.update("UPDATE seguridad.siem_evento SET procesado = true WHERE id_evento = ?", e.getIdEvento());
                });
                avisos.forEach(this::notificar);
            } catch (Exception ex) {
                // Se marca procesado para que un evento defectuoso no detenga la cola.
                log.error("SIEM: error correlacionando el evento {}: {}", e.getIdEvento(), ex.getMessage());
                jdbc.update("UPDATE seguridad.siem_evento SET procesado = true WHERE id_evento = ?", e.getIdEvento());
            }
        }
    }

    /** Retención: se conservan 180 días; los eventos que son evidencia de una alerta no se borran. */
    @Scheduled(cron = "0 30 3 * * *", zone = "America/Guayaquil")
    public void aplicarRetencion() {
        try {
            int n = jdbc.update("""
                    DELETE FROM seguridad.siem_evento e
                    WHERE e.id_turno IS NULL AND e.procesado
                      AND e.fecha_hora < now() - interval '180 days'
                      AND e.id_sesion IS NULL AND e.id_auditoria IS NULL
                      AND NOT EXISTS (SELECT 1 FROM seguridad.siem_alerta_evento ae WHERE ae.id_evento = e.id_evento)
                    """);
            if (n > 0) log.info("SIEM: retención, {} eventos antiguos depurados", n);
        } catch (Exception ex) {
            log.warn("SIEM: no se aplicó la retención: {}", ex.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Reglas
    // ------------------------------------------------------------------

    public Map<String, Regla> reglas(Long idTurno) {
        String sql = idTurno == null
                ? "SELECT r.id_regla, r.codigo, r.nombre, r.severidad, r.activa, r.umbral, r.ventana_min, r.excepcion_activa FROM seguridad.siem_regla r"
                : """
                  SELECT r.id_regla, r.codigo, r.nombre, r.severidad, t.activa, t.umbral, r.ventana_min, t.excepcion_activa
                  FROM seguridad.siem_regla r JOIN seguridad.siem_turno_regla t ON t.id_regla = r.id_regla AND t.id_turno = ?
                  """;
        Map<String, Regla> m = new HashMap<>();
        Object[] args = idTurno == null ? new Object[0] : new Object[]{idTurno};
        jdbc.query(sql, rs -> {
            m.put(rs.getString(2), new Regla(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4),
                    rs.getBoolean(5), (Integer) rs.getObject(6), rs.getInt(7), rs.getBoolean(8)));
        }, args);
        return m;
    }

    /** Versión para la simulación: la hora de detección es la hora simulada del evento. */
    void correlacionar(SiemEventoDTO e, Map<String, Regla> reglas) {
        correlacionar(e, reglas, e.getFechaHora(), new ArrayList<>());
    }

    private void correlacionar(SiemEventoDTO e, Map<String, Regla> reglas, LocalDateTime deteccion, List<Aviso> avisos) {
        boolean login = SiemEventoDTO.LOGIN.equals(e.getCodigo());
        boolean fallo = login && SiemEventoDTO.FALLIDO.equals(e.getResultado());
        boolean exito = login && SiemEventoDTO.EXITOSO.equals(e.getResultado());
        String desde = texto(e.getIp()).isEmpty() ? "" : " desde " + e.getIp();

        // R1 Fuerza bruta
        Regla r1 = reglas.get("R1");
        if (fallo && activa(r1) && tiene(e.getCuenta())) {
            List<Long> fallos = fallosPrevios(e, r1.ventana());
            if (fallos.size() >= r1.umbral()) levantar(r1, e.getCuenta(), fallos, e.getCuenta() + desde, e, deteccion, avisos);
        }

        // R8 Rociado de contraseñas
        Regla r8 = reglas.get("R8");
        if (fallo && activa(r8) && tiene(e.getIp())) {
            Integer cuentas = jdbc.queryForObject("""
                    SELECT count(DISTINCT lower(cuenta)) FROM seguridad.siem_evento
                    WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND codigo = 'LOGIN' AND resultado = 'Fallido'
                      AND ip = ? AND fecha_hora BETWEEN ? AND ?
                    """, Integer.class, e.getIdTurno(), e.getIp(), e.getFechaHora().minusMinutes(r8.ventana()), e.getFechaHora());
            if (cuentas != null && cuentas >= r8.umbral()) {
                List<Long> ids = jdbc.queryForList("""
                        SELECT id_evento FROM seguridad.siem_evento
                        WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND codigo = 'LOGIN' AND resultado = 'Fallido'
                          AND ip = ? AND fecha_hora BETWEEN ? AND ? ORDER BY id_evento
                        """, Long.class, e.getIdTurno(), e.getIp(), e.getFechaHora().minusMinutes(r8.ventana()), e.getFechaHora());
                levantar(r8, e.getIp(), ids, e.getIp() + " contra " + cuentas + " cuentas", e, deteccion, avisos);
            }
        }

        if (exito && tiene(e.getCuenta())) {
            // R2 Éxito tras fallos
            Regla r2 = reglas.get("R2");
            if (activa(r2)) {
                List<Long> previos = fallosPrevios(e, r2.ventana());
                if (previos.size() >= r2.umbral()) {
                    List<Long> ids = new ArrayList<>(previos);
                    ids.add(e.getIdEvento());
                    levantar(r2, e.getCuenta(), ids, e.getCuenta() + desde, e, deteccion, avisos);
                }
            }
            // R3 Cuenta privilegiada desde ubicación inusual
            Regla r3 = reglas.get("R3");
            if (activa(r3) && e.isPrivilegiada() && ubicacionInusual(e)) {
                levantar(r3, e.getCuenta(), List.of(e.getIdEvento()),
                        e.getCuenta() + " desde " + e.getUbicacion() + " (" + e.getIp() + ")", e, deteccion, avisos);
            }
        }

        // R4 Exportación masiva
        Regla r4 = reglas.get("R4");
        if (SiemEventoDTO.EXPORTACION.equals(e.getCodigo()) && activa(r4) && e.getCantidad() != null
                && e.getCantidad() >= r4.umbral() && !(r4.excepcion() && e.isCuentaServicio())) {
            levantar(r4, texto(e.getCuenta()), List.of(e.getIdEvento()),
                    texto(e.getCuenta()) + ": " + e.getCantidad() + " registros", e, deteccion, avisos);
        }

        // R5 Indicadores de compromiso
        Regla r5 = reglas.get("R5");
        if (activa(r5)) {
            List<String> ioc = jdbc.queryForList("""
                    SELECT valor FROM seguridad.siem_indicador
                    WHERE activo AND id_turno IS NOT DISTINCT FROM ?::bigint
                      AND ((tipo = 'DOMINIO' AND (lower(valor) = lower(?) OR lower(?) LIKE '%.' || lower(valor)))
                        OR (tipo = 'IP' AND valor = ?)
                        OR (tipo = 'CUENTA' AND lower(valor) = lower(?)))
                    ORDER BY CASE tipo WHEN 'DOMINIO' THEN 0 WHEN 'IP' THEN 1 ELSE 2 END LIMIT 1
                    """, String.class, e.getIdTurno(), texto(e.getDominio()), texto(e.getDominio()), texto(e.getIp()), texto(e.getCuenta()));
            if (!ioc.isEmpty()) {
                levantar(r5, ioc.get(0), List.of(e.getIdEvento()), "Indicador " + ioc.get(0), e, deteccion, avisos);
            }
        }

        // R6 Cuenta deshabilitada
        Regla r6 = reglas.get("R6");
        if (activa(r6) && e.isDeshabilitada()) {
            levantar(r6, texto(e.getCuenta()), List.of(e.getIdEvento()), texto(e.getCuenta()) + " (" + texto(e.getIp()) + ")", e, deteccion, avisos);
        }

        // R7 Cambio de credenciales tras acceso sospechoso
        Regla r7 = reglas.get("R7");
        if (SiemEventoDTO.CAMBIO_CREDENCIAL.equals(e.getCodigo()) && activa(r7)) {
            String afectada = tiene(e.getCuentaAfectada()) ? e.getCuentaAfectada() : texto(e.getCuenta());
            Integer previas = jdbc.queryForObject("""
                    SELECT count(*) FROM seguridad.siem_alerta a
                    JOIN seguridad.siem_regla r ON r.id_regla = a.id_regla
                    WHERE a.id_turno IS NOT DISTINCT FROM ?::bigint AND r.codigo IN ('R1','R2','R3','R5','R8')
                      AND a.fecha_ultimo_evento BETWEEN ? AND ?
                      AND EXISTS (SELECT 1 FROM seguridad.siem_alerta_evento ae
                                  JOIN seguridad.siem_evento ev ON ev.id_evento = ae.id_evento
                                  WHERE ae.id_alerta = a.id_alerta AND lower(ev.cuenta) IN (lower(?), lower(?)))
                    """, Integer.class, e.getIdTurno(), e.getFechaHora().minusMinutes(r7.ventana()), e.getFechaHora().plusMinutes(1),
                    afectada, texto(e.getCuenta()));
            if (previas != null && previas > 0) {
                levantar(r7, afectada, List.of(e.getIdEvento()), afectada + ": credenciales modificadas", e, deteccion, avisos);
            }
        }

        // R9 Eliminación masiva
        Regla r9 = reglas.get("R9");
        if (SiemEventoDTO.BD_DELETE.equals(e.getCodigo()) && activa(r9) && tiene(e.getCuenta())) {
            List<Long> ids = jdbc.queryForList("""
                    SELECT id_evento FROM seguridad.siem_evento
                    WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND codigo = 'BD_DELETE' AND lower(cuenta) = lower(?)
                      AND fecha_hora BETWEEN ? AND ? AND id_evento <= ? ORDER BY id_evento
                    """, Long.class, e.getIdTurno(), e.getCuenta(), e.getFechaHora().minusMinutes(r9.ventana()), e.getFechaHora(), e.getIdEvento());
            if (ids.size() >= r9.umbral()) levantar(r9, e.getCuenta(), ids, e.getCuenta() + ": " + ids.size() + " eliminaciones", e, deteccion, avisos);
        }

        // R10 Cambio de privilegios
        Regla r10 = reglas.get("R10");
        if (SiemEventoDTO.CAMBIO_ROL.equals(e.getCodigo()) && activa(r10)) {
            String objetivo = tiene(e.getCuentaAfectada()) ? e.getCuentaAfectada() : texto(e.getAccion());
            levantar(r10, objetivo, List.of(e.getIdEvento()), objetivo + " (por " + texto(e.getCuenta()) + ")", e, deteccion, avisos);
        }

        // R11 Patrón de ataque
        Regla r11 = reglas.get("R11");
        if (SiemEventoDTO.PATRON_ATAQUE.equals(e.getCodigo()) && activa(r11)) {
            levantar(r11, texto(e.getIp()), List.of(e.getIdEvento()), texto(e.getIp()) + ": " + texto(e.getAccion()), e, deteccion, avisos);
        }

        // R12 Accesos denegados
        Regla r12 = reglas.get("R12");
        if (SiemEventoDTO.ACCESO_DENEGADO.equals(e.getCodigo()) && activa(r12) && tiene(e.getIp())) {
            List<Long> ids = jdbc.queryForList("""
                    SELECT id_evento FROM seguridad.siem_evento
                    WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND codigo = 'ACCESO_DENEGADO' AND ip = ?
                      AND fecha_hora BETWEEN ? AND ? AND id_evento <= ? ORDER BY id_evento
                    """, Long.class, e.getIdTurno(), e.getIp(), e.getFechaHora().minusMinutes(r12.ventana()), e.getFechaHora(), e.getIdEvento());
            if (ids.size() >= r12.umbral()) levantar(r12, e.getIp(), ids, e.getIp() + ": " + ids.size() + " accesos denegados", e, deteccion, avisos);
        }
    }

    /** Fallos de la cuenta dentro de la ventana y posteriores a su último inicio exitoso. */
    private List<Long> fallosPrevios(SiemEventoDTO e, int minutos) {
        return jdbc.queryForList("""
                SELECT id_evento FROM seguridad.siem_evento
                WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND codigo = 'LOGIN' AND resultado = 'Fallido'
                  AND lower(cuenta) = lower(?) AND fecha_hora BETWEEN ? AND ? AND id_evento <= ?
                  AND id_evento > COALESCE((SELECT max(id_evento) FROM seguridad.siem_evento
                        WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND codigo = 'LOGIN' AND resultado = 'Exitoso'
                          AND lower(cuenta) = lower(?) AND id_evento < ?), 0)
                ORDER BY id_evento
                """, Long.class, e.getIdTurno(), e.getCuenta(), e.getFechaHora().minusMinutes(minutos), e.getFechaHora(), e.getIdEvento(),
                e.getIdTurno(), e.getCuenta(), e.getIdEvento());
    }

    private boolean ubicacionInusual(SiemEventoDTO e) {
        if (!tiene(e.getUbicacion()) || UBICACIONES_HABITUALES.contains(e.getUbicacion())) return false;
        if (!"Internet".equals(e.getUbicacion())) return true;
        // Evento real: inusual si la cuenta nunca había entrado desde esa IP pública en 90 días.
        Integer previas = jdbc.queryForObject("""
                SELECT count(*) FROM seguridad.siem_evento
                WHERE id_turno IS NULL AND codigo = 'LOGIN' AND resultado = 'Exitoso'
                  AND lower(cuenta) = lower(?) AND ip = ? AND id_evento < ? AND fecha_hora >= ?
                """, Integer.class, e.getCuenta(), e.getIp(), e.getIdEvento(), e.getFechaHora().minusDays(90));
        return previas == null || previas == 0;
    }

    private void levantar(Regla r, String clave, List<Long> eventos, String entidad, SiemEventoDTO e,
                          LocalDateTime deteccion, List<Aviso> avisos) {
        String claveCorta = recorta(clave, 150);
        String entidadCorta = recorta(entidad, 250);
        List<Long> abierta = jdbc.queryForList("""
                SELECT id_alerta FROM seguridad.siem_alerta
                WHERE id_regla = ? AND clave = ? AND estado = 'ABIERTA' AND id_turno IS NOT DISTINCT FROM ?::bigint
                  AND fecha_ultimo_evento >= ? ORDER BY id_alerta DESC LIMIT 1
                """, Long.class, r.id(), claveCorta, e.getIdTurno(), e.getFechaHora().minusMinutes(MINUTOS_AGRUPAR));

        long idAlerta;
        if (!abierta.isEmpty()) {
            idAlerta = abierta.get(0);
            jdbc.update("UPDATE seguridad.siem_alerta SET fecha_ultimo_evento = ?, entidad = ? WHERE id_alerta = ?",
                    e.getFechaHora(), entidadCorta, idAlerta);
        } else {
            Long nuevo = jdbc.queryForObject("""
                    INSERT INTO seguridad.siem_alerta (id_regla, severidad, clave, entidad, fecha_deteccion,
                                                       fecha_ultimo_evento, id_usuario_afectado, id_turno)
                    VALUES (?, ?, ?, ?, ?, ?, COALESCE((SELECT id_usuario FROM usuarios.usuario WHERE lower(correo) = lower(?)), ?::bigint), ?)
                    RETURNING id_alerta
                    """, Long.class, r.id(), r.severidad(), claveCorta, entidadCorta, deteccion, e.getFechaHora(),
                    texto(e.getCuentaAfectada()), e.getIdUsuario(), e.getIdTurno());
            idAlerta = nuevo == null ? 0 : nuevo;
            if (e.getIdTurno() == null) avisos.add(new Aviso(r.codigo() + " " + r.nombre(), r.severidad(), entidadCorta, idAlerta));
        }
        for (Long id : eventos) {
            jdbc.update("INSERT INTO seguridad.siem_alerta_evento (id_alerta, id_evento) VALUES (?, ?) ON CONFLICT DO NOTHING", idAlerta, id);
        }
    }

    /** Las alertas altas y críticas llegan a la campanita de los administradores. */
    private void notificar(Aviso a) {
        if (!"ALTA".equals(a.severidad()) && !"CRITICA".equals(a.severidad())) return;
        try {
            List<Long> admins = jdbc.queryForList("""
                    SELECT u.id_usuario FROM usuarios.usuario u JOIN usuarios.roles r ON r.id_rol = u.id_rol
                    WHERE r.nombre_rol = 'Administrador'
                    """, Long.class);
            Map<String, String> vars = Map.of("regla", a.regla(), "entidad", a.entidad(),
                    "severidad", "CRITICA".equals(a.severidad()) ? "crítica" : "alta");
            for (Long id : admins) {
                notificaciones.crearYEnviarNotificacion(id, "alerta_siem", vars,
                        new HashMap<>(Map.of("idAlerta", a.idAlerta())),
                        "/menu-principal/PanelAuditorias/auditorias-users", "gpp_maybe");
            }
        } catch (Exception ex) {
            log.warn("SIEM: no se pudo notificar la alerta {}: {}", a.idAlerta(), ex.getMessage());
        }
    }

    private static boolean activa(Regla r) {
        return r != null && r.activa();
    }

    private static boolean tiene(String s) {
        return s != null && !s.isBlank();
    }

    private static String texto(String s) {
        return s == null ? "" : s;
    }

    private static String recorta(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
