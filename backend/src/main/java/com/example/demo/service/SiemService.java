package com.example.demo.service;

import com.example.demo.config.IpCliente;
import com.example.demo.dto.SiemEventoDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSetMetaData;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

/** Consultas, triaje, reglas, indicadores e incidentes del SIEM. idTurno NULL = datos reales. */
@Service
@RequiredArgsConstructor
public class SiemService {

    private static final Set<String> MOTIVOS = Set.of("FALSO_POSITIVO", "ACTIVIDAD_AUTORIZADA", "SIN_INDICIOS");
    private static final List<String> FASES = List.of("ABIERTO", "CONTENIDO", "ERRADICADO", "RECUPERADO", "CERRADO");

    private final JdbcTemplate jdbc;
    private final SiemIpBloqueadaService ips;
    private final SiemEventoService eventos;
    private final SiemEscenarios escenarios;
    private final ObjectMapper json = new ObjectMapper();

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    /** columna_snake -> columnaCamel y fechas como texto ISO local (hora de Ecuador). */
    private static final RowMapper<Map<String, Object>> FILA = (rs, i) -> {
        ResultSetMetaData md = rs.getMetaData();
        Map<String, Object> m = new LinkedHashMap<>();
        for (int c = 1; c <= md.getColumnCount(); c++) {
            String[] p = md.getColumnLabel(c).split("_");
            StringBuilder k = new StringBuilder(p[0]);
            for (int j = 1; j < p.length; j++) k.append(Character.toUpperCase(p[j].charAt(0))).append(p[j].substring(1));
            Object v = rs.getObject(c);
            m.put(k.toString(), v instanceof Timestamp t ? t.toLocalDateTime().toString() : v);
        }
        return m;
    };

    private List<Map<String, Object>> filas(String sql, Object... args) {
        return jdbc.query(sql, FILA, args);
    }

    private Map<String, Object> fila(String sql, String noEncontrado, Object... args) {
        List<Map<String, Object>> l = filas(sql, args);
        if (l.isEmpty()) throw new NoSuchElementException(noEncontrado);
        return l.get(0);
    }

    public Long idUsuario(String correo) {
        List<Long> l = jdbc.queryForList("SELECT id_usuario FROM usuarios.usuario WHERE lower(correo) = lower(?)", Long.class, correo);
        return l.isEmpty() ? null : l.get(0);
    }

    // ------------------------------------------------------------------
    // Indicadores del tablero
    // ------------------------------------------------------------------

    public Map<String, Object> resumen(Long idTurno, int horas) {
        LocalDateTime desde = inicio(idTurno, horas);
        Map<String, Object> m = fila("""
                SELECT
                  (SELECT count(*) FROM seguridad.siem_evento WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND fecha_hora >= ?) AS eventos,
                  (SELECT count(*) FROM seguridad.siem_alerta WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND estado = 'ABIERTA') AS alertas_abiertas,
                  (SELECT count(*) FROM seguridad.siem_alerta WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND estado = 'ABIERTA' AND severidad = 'CRITICA') AS criticas_abiertas,
                  (SELECT count(*) FROM seguridad.siem_alerta WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND fecha_deteccion >= ?) AS alertas,
                  (SELECT count(*) FROM seguridad.siem_incidente WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND fecha_declaracion >= ?) AS incidentes,
                  (SELECT count(*) FROM seguridad.siem_incidente WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND estado <> 'CERRADO') AS incidentes_abiertos,
                  (SELECT count(*) FROM seguridad.siem_alerta WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND fecha_deteccion >= ? AND estado <> 'ABIERTA') AS decididas,
                  (SELECT count(*) FROM seguridad.siem_alerta WHERE id_turno IS NOT DISTINCT FROM ?::bigint AND fecha_deteccion >= ? AND motivo_cierre = 'FALSO_POSITIVO') AS falsos_positivos
                """, "", idTurno, desde, idTurno, idTurno, idTurno, desde, idTurno, desde, idTurno, idTurno, desde, idTurno, desde);

        if (idTurno == null) {
            // MTTD: del primer evento de la alerta a su detección. MTTR: de la detección a la decisión.
            m.putAll(fila("""
                    SELECT round(avg(extract(epoch FROM a.fecha_deteccion - p.primero))::numeric / 60, 1)::float AS mttd_min,
                           round((avg(extract(epoch FROM a.fecha_decision - a.fecha_deteccion)) FILTER (WHERE a.fecha_decision IS NOT NULL))::numeric / 60, 1)::float AS mttr_min
                    FROM seguridad.siem_alerta a
                    JOIN LATERAL (SELECT min(e.fecha_hora) AS primero FROM seguridad.siem_alerta_evento ae
                                  JOIN seguridad.siem_evento e ON e.id_evento = ae.id_evento WHERE ae.id_alerta = a.id_alerta) p ON true
                    WHERE a.id_turno IS NULL AND a.fecha_deteccion >= ?
                    """, "", desde));
        } else {
            m.putAll(estadisticasTurno(idTurno));
        }
        return m;
    }

    /** En la simulación se conoce la verdad de terreno, así que se puede medir el acierto del triaje. */
    private Map<String, Object> estadisticasTurno(Long idTurno) {
        return fila("""
                WITH al AS (
                  SELECT a.*, EXISTS (SELECT 1 FROM seguridad.siem_alerta_evento ae JOIN seguridad.siem_evento e ON e.id_evento = ae.id_evento
                                      WHERE ae.id_alerta = a.id_alerta AND e.malicioso) AS verdadera
                  FROM seguridad.siem_alerta a WHERE a.id_turno = ?)
                SELECT
                  (SELECT count(*) FROM al WHERE estado <> 'ABIERTA' AND (estado = 'INCIDENTE') = verdadera) AS correctas,
                  (SELECT count(*) FROM al WHERE verdadera) AS verdaderos,
                  (SELECT count(*) FROM al WHERE NOT verdadera) AS no_maliciosas,
                  EXISTS (SELECT 1 FROM seguridad.siem_evento WHERE id_turno = ? AND malicioso) AS hubo_ataque,
                  round((extract(epoch FROM (SELECT min(fecha_deteccion) FROM al WHERE verdadera)
                       - (SELECT min(fecha_hora) FROM seguridad.siem_evento WHERE id_turno = ? AND malicioso)) / 60)::numeric, 1)::float AS mttd_min,
                  NULL::float AS mttr_min
                """, "", idTurno, idTurno, idTurno);
    }

    private static LocalDateTime inicio(Long idTurno, int horas) {
        if (idTurno != null || horas <= 0) return LocalDateTime.of(2000, 1, 1, 0, 0);
        return SiemEventoService.ahora().minusHours(horas);
    }

    // ------------------------------------------------------------------
    // Eventos
    // ------------------------------------------------------------------

    public List<Map<String, Object>> fuentes() {
        return filas("SELECT id_fuente, codigo, nombre, descripcion, icono FROM seguridad.siem_fuente ORDER BY id_fuente");
    }

    public Map<String, Object> eventos(Long idTurno, int horas, String fuente, String q, int pagina, int tam) {
        StringBuilder w = new StringBuilder(" WHERE e.id_turno IS NOT DISTINCT FROM ?::bigint AND e.fecha_hora >= ? ");
        List<Object> args = new ArrayList<>(List.of(inicio(idTurno, horas)));
        args.add(0, idTurno);
        if (fuente != null && !fuente.isBlank()) {
            w.append(" AND f.codigo = ? ");
            args.add(fuente);
        }
        if (q != null && !q.isBlank()) {
            w.append("""
                     AND concat_ws(' ', e.cuenta, e.cuenta_afectada, e.ip, e.dominio, e.accion, e.detalle, e.host, e.ubicacion, e.resultado, e.rol) ILIKE ? ESCAPE '\\' """);
            args.add("%" + q.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        String from = " FROM seguridad.siem_evento e JOIN seguridad.siem_fuente f ON f.id_fuente = e.id_fuente " + w;
        Long total = jdbc.queryForObject("SELECT count(*)" + from, Long.class, args.toArray());
        int limite = Math.max(1, Math.min(tam, 5000));
        args.add(limite);
        args.add((long) Math.max(0, pagina - 1) * limite);
        List<Map<String, Object>> lista = filas("""
                SELECT e.id_evento, e.fecha_hora, f.codigo AS fuente, f.nombre AS fuente_nombre, f.icono, e.codigo, e.host, e.cuenta,
                       e.rol, e.accion, e.resultado, e.detalle, e.ip, e.ubicacion, e.dominio, e.cantidad, e.id_sesion, e.id_auditoria
                """ + from + " ORDER BY e.fecha_hora DESC, e.id_evento DESC LIMIT ? OFFSET ?", args.toArray());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("total", total);
        m.put("eventos", lista);
        return m;
    }

    // ------------------------------------------------------------------
    // Alertas y triaje
    // ------------------------------------------------------------------

    private static final String SQL_ALERTA = """
            SELECT a.id_alerta, r.codigo AS regla, r.nombre AS regla_nombre, a.severidad, a.entidad, a.clave, a.estado,
                   a.fecha_deteccion, a.fecha_ultimo_evento, a.fecha_decision, a.motivo_cierre, a.notas,
                   a.id_usuario_afectado, a.id_incidente, i.codigo AS incidente_codigo, a.id_turno,
                   trim(concat_ws(' ', an.nombre, an.apellido)) AS analista,
                   (SELECT count(*) FROM seguridad.siem_alerta_evento ae WHERE ae.id_alerta = a.id_alerta) AS total_eventos
            FROM seguridad.siem_alerta a
            JOIN seguridad.siem_regla r ON r.id_regla = a.id_regla
            LEFT JOIN seguridad.siem_incidente i ON i.id_incidente = a.id_incidente
            LEFT JOIN usuarios.usuario an ON an.id_usuario = a.id_usuario_analista
            """;

    public List<Map<String, Object>> alertas(Long idTurno) {
        return filas(SQL_ALERTA + """
                WHERE a.id_turno IS NOT DISTINCT FROM ?::bigint
                ORDER BY (a.estado = 'ABIERTA') DESC,
                         CASE WHEN a.estado = 'ABIERTA' THEN CASE a.severidad WHEN 'CRITICA' THEN 0 WHEN 'ALTA' THEN 1 WHEN 'MEDIA' THEN 2 ELSE 3 END END,
                         a.fecha_deteccion DESC, a.id_alerta DESC
                LIMIT 200
                """, idTurno);
    }

    public Map<String, Object> alerta(Long id) {
        Map<String, Object> a = fila(SQL_ALERTA + " WHERE a.id_alerta = ?", "La alerta no existe.", id);
        Map<String, Object> r = fila("SELECT descripcion, preguntas::text AS preguntas FROM seguridad.siem_regla WHERE codigo = ?", "", a.get("regla"));
        a.put("descripcion", r.get("descripcion"));
        a.put("preguntas", leerLista((String) r.get("preguntas")));
        List<Map<String, Object>> evs = filas("""
                SELECT e.id_evento, e.fecha_hora, f.nombre AS fuente_nombre, e.accion, e.resultado, e.detalle, e.cuenta, e.rol, e.ip,
                       e.ubicacion, e.datos_personales
                FROM seguridad.siem_alerta_evento ae
                JOIN seguridad.siem_evento e ON e.id_evento = ae.id_evento
                JOIN seguridad.siem_fuente f ON f.id_fuente = e.id_fuente
                WHERE ae.id_alerta = ? ORDER BY e.fecha_hora, e.id_evento LIMIT 200
                """, id);
        a.put("eventos", evs);
        boolean datosPersonales = evs.stream().anyMatch(e -> Boolean.TRUE.equals(e.get("datosPersonales")));
        a.put("datosPersonales", datosPersonales);

        if (a.get("idUsuarioAfectado") != null) {
            a.put("usuarioAfectado", filas("""
                    SELECT u.id_usuario, trim(concat_ws(' ', u.nombre, u.apellido)) AS nombre, u.correo, r.nombre_rol AS rol, u.estado_validacion AS estado,
                           (SELECT count(*) FROM seguridad.sesiones s JOIN seguridad.seguridad g ON g.id_seguridad = s.id_seguridad
                             WHERE g.id_usuario = u.id_usuario AND s.accion = 'ACTIVA') AS sesiones_activas
                    FROM usuarios.usuario u LEFT JOIN usuarios.roles r ON r.id_rol = u.id_rol WHERE u.id_usuario = ?
                    """, a.get("idUsuarioAfectado")).stream().findFirst().orElse(null));
        }

        if (a.get("idTurno") != null && !"ABIERTA".equals(a.get("estado"))) {
            List<String> grupos = jdbc.queryForList("""
                    SELECT e.grupo FROM seguridad.siem_alerta_evento ae JOIN seguridad.siem_evento e ON e.id_evento = ae.id_evento
                    WHERE ae.id_alerta = ? AND e.grupo IS NOT NULL ORDER BY e.malicioso DESC, e.id_evento LIMIT 1
                    """, String.class, id);
            Boolean verdadera = jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM seguridad.siem_alerta_evento ae JOIN seguridad.siem_evento e ON e.id_evento = ae.id_evento
                                   WHERE ae.id_alerta = ? AND e.malicioso)
                    """, Boolean.class, id);
            boolean correcta = "INCIDENTE".equals(a.get("estado")) == Boolean.TRUE.equals(verdadera);
            StringBuilder nota = new StringBuilder(escenarios.nota(grupos.isEmpty() ? null : grupos.get(0)));
            if (correcta && Boolean.TRUE.equals(verdadera)) {
                nota.append(" Siguiente fase: contención, preservando la evidencia.");
                if (datosPersonales) nota.append(" Hay datos personales involucrados: notificar al delegado de protección de datos.");
            }
            Map<String, Object> ret = new LinkedHashMap<>();
            ret.put("correcta", correcta);
            ret.put("titulo", correcta ? "Decisión correcta." : Boolean.TRUE.equals(verdadera)
                    ? "Era un incidente." : "Era un falso positivo o un evento sin incidente.");
            ret.put("nota", nota.toString());
            a.put("retroalimentacion", ret);
        }
        return a;
    }

    @Transactional
    public Map<String, Object> decidir(Long idAlerta, String decision, String motivo, String notas, Long idIncidente, Long analista) {
        Map<String, Object> a = fila("SELECT * FROM seguridad.siem_alerta WHERE id_alerta = ? FOR UPDATE", "La alerta no existe.", idAlerta);
        if (!"ABIERTA".equals(a.get("estado"))) throw new IllegalArgumentException("La alerta ya fue decidida.");
        Long idTurno = (Long) a.get("idTurno");
        LocalDateTime ahora = SiemEventoService.ahora();

        if ("CERRADA".equals(decision)) {
            String m = motivo == null || motivo.isBlank() ? "SIN_INDICIOS" : motivo;
            if (!MOTIVOS.contains(m)) throw new IllegalArgumentException("Motivo de cierre no válido.");
            jdbc.update("""
                    UPDATE seguridad.siem_alerta SET estado = 'CERRADA', motivo_cierre = ?, notas = ?, id_usuario_analista = ?, fecha_decision = ?
                    WHERE id_alerta = ?
                    """, m, notas, analista, ahora, idAlerta);
        } else if ("INCIDENTE".equals(decision)) {
            Long inc = idIncidente;
            if (inc != null) {
                Map<String, Object> i = fila("SELECT id_turno, estado FROM seguridad.siem_incidente WHERE id_incidente = ?", "El incidente no existe.", inc);
                if (!java.util.Objects.equals(i.get("idTurno"), idTurno) || "CERRADO".equals(i.get("estado")))
                    throw new IllegalArgumentException("No se puede asociar la alerta a ese incidente.");
            } else {
                inc = crearIncidente(a, idTurno, notas, analista, ahora);
            }
            jdbc.update("""
                    UPDATE seguridad.siem_alerta SET estado = 'INCIDENTE', notas = ?, id_usuario_analista = ?, fecha_decision = ?, id_incidente = ?
                    WHERE id_alerta = ?
                    """, notas, analista, ahora, inc, idAlerta);
            if (datosPersonales(idAlerta)) {
                jdbc.update("UPDATE seguridad.siem_incidente SET datos_personales = true WHERE id_incidente = ?", inc);
            }
            bitacora(inc, "ABIERTO", "Alerta asociada", "Alerta #" + idAlerta + ": " + a.get("entidad"), analista);
        } else {
            throw new IllegalArgumentException("Decisión no válida.");
        }
        return alerta(idAlerta);
    }

    private Long crearIncidente(Map<String, Object> a, Long idTurno, String notas, Long analista, LocalDateTime ahora) {
        String regla = jdbc.queryForObject("SELECT nombre FROM seguridad.siem_regla WHERE id_regla = ?", String.class, a.get("idRegla"));
        Long id = jdbc.queryForObject("SELECT nextval(pg_get_serial_sequence('seguridad.siem_incidente', 'id_incidente'))", Long.class);
        String codigo = String.format("%s-%d-%04d", idTurno == null ? "INC" : "SIM", ahora.getYear(), id);
        jdbc.update("""
                INSERT INTO seguridad.siem_incidente (id_incidente, codigo, titulo, severidad, descripcion, fecha_declaracion,
                                                      id_usuario_afectado, id_usuario_declara, id_turno)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, codigo, regla, a.get("severidad"), notas == null || notas.isBlank() ? a.get("entidad") : notas, ahora,
                a.get("idUsuarioAfectado"), analista, idTurno);
        bitacora(id, "ABIERTO", "Incidente declarado", String.valueOf(a.get("entidad")), analista);
        return id;
    }

    private boolean datosPersonales(Long idAlerta) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM seguridad.siem_alerta_evento ae JOIN seguridad.siem_evento e ON e.id_evento = ae.id_evento
                               WHERE ae.id_alerta = ? AND e.datos_personales)
                """, Boolean.class, idAlerta));
    }

    /** Deshace un cierre equivocado. Una alerta ya elevada a incidente se gestiona desde el incidente. */
    public Map<String, Object> reabrir(Long idAlerta) {
        int n = jdbc.update("""
                UPDATE seguridad.siem_alerta SET estado = 'ABIERTA', motivo_cierre = NULL, fecha_decision = NULL, id_usuario_analista = NULL
                WHERE id_alerta = ? AND estado = 'CERRADA' AND id_turno IS NULL
                """, idAlerta);
        if (n == 0) throw new IllegalArgumentException("Solo se pueden reabrir alertas reales cerradas sin incidente.");
        return alerta(idAlerta);
    }

    // ------------------------------------------------------------------
    // Reglas
    // ------------------------------------------------------------------

    public List<Map<String, Object>> reglas(Long idTurno) {
        return filas("""
                SELECT r.id_regla, r.codigo, r.nombre, r.descripcion, r.severidad,
                       COALESCE(t.activa, r.activa) AS activa, COALESCE(t.umbral, r.umbral) AS umbral,
                       r.umbral_etiqueta, r.umbral_min, r.umbral_max, r.umbral_paso, r.ventana_min, r.excepcion_etiqueta,
                       COALESCE(t.excepcion_activa, r.excepcion_activa) AS excepcion_activa, r.fecha_modificacion,
                       trim(concat_ws(' ', u.nombre, u.apellido)) AS modificado_por,
                       (SELECT count(*) FROM seguridad.siem_alerta a WHERE a.id_regla = r.id_regla AND a.id_turno IS NOT DISTINCT FROM ?::bigint) AS total_alertas
                FROM seguridad.siem_regla r
                LEFT JOIN seguridad.siem_turno_regla t ON t.id_regla = r.id_regla AND t.id_turno = ?::bigint
                LEFT JOIN usuarios.usuario u ON u.id_usuario = r.id_usuario_modifico
                ORDER BY r.id_regla
                """, idTurno, idTurno);
    }

    @Transactional
    public void actualizarRegla(int idRegla, Long idTurno, boolean activa, Integer umbral, boolean excepcion, Long idUsuario, String correo) {
        Map<String, Object> r = fila("SELECT * FROM seguridad.siem_regla WHERE id_regla = ?", "La regla no existe.", idRegla);
        Integer min = (Integer) r.get("umbralMin"), max = (Integer) r.get("umbralMax");
        Integer valor = r.get("umbral") == null ? null : umbral;
        if (r.get("umbral") != null && (valor == null || valor < min || valor > max)) {
            throw new IllegalArgumentException("El umbral debe estar entre " + min + " y " + max + ".");
        }
        boolean exc = excepcion && r.get("excepcionEtiqueta") != null;
        if (idTurno != null) {
            jdbc.update("UPDATE seguridad.siem_turno_regla SET activa = ?, umbral = ?, excepcion_activa = ? WHERE id_turno = ? AND id_regla = ?",
                    activa, valor, exc, idTurno, idRegla);
            return;
        }
        jdbc.update("""
                UPDATE seguridad.siem_regla SET activa = ?, umbral = ?, excepcion_activa = ?, id_usuario_modifico = ?, fecha_modificacion = ?
                WHERE id_regla = ?
                """, activa, valor, exc, idUsuario, SiemEventoService.ahora(), idRegla);
        registrarConfig(correo, idUsuario, "Cambio de regla SIEM", r.get("codigo") + ": " + (activa ? "activa" : "inactiva")
                + (valor != null ? ", umbral " + r.get("umbral") + " → " + valor : "") + (exc ? ", con excepción" : ""));
    }

    private void registrarConfig(String correo, Long idUsuario, String accion, String detalle) {
        eventos.registrar(SiemEventoDTO.builder().fuente(SiemEventoDTO.PORTAL).codigo("CONFIG_SIEM").accion(accion)
                .resultado(SiemEventoDTO.EXITOSO).host(SiemEventoService.HOST).cuenta(correo).idUsuario(idUsuario)
                .privilegiada(true).detalle(detalle).build());
    }

    // ------------------------------------------------------------------
    // Indicadores de compromiso
    // ------------------------------------------------------------------

    public List<Map<String, Object>> indicadores(Long idTurno) {
        return filas("""
                SELECT i.id_indicador, i.tipo, i.valor, i.origen, i.descripcion, i.activo, i.fecha_registro,
                       trim(concat_ws(' ', u.nombre, u.apellido)) AS registrado_por,
                       (SELECT count(*) FROM seguridad.siem_evento e WHERE e.id_turno IS NOT DISTINCT FROM i.id_turno
                          AND CASE i.tipo WHEN 'IP' THEN e.ip = i.valor
                                          WHEN 'DOMINIO' THEN lower(e.dominio) = lower(i.valor)
                                          ELSE lower(e.cuenta) = lower(i.valor) END) AS coincidencias
                FROM seguridad.siem_indicador i LEFT JOIN usuarios.usuario u ON u.id_usuario = i.id_usuario
                WHERE i.id_turno IS NOT DISTINCT FROM ?::bigint ORDER BY i.id_indicador DESC
                """, idTurno);
    }

    public void crearIndicador(String tipo, String valorCrudo, String origen, String descripcion, Long idUsuario, String correo) {
        String valor = valorCrudo == null ? "" : valorCrudo.trim().toLowerCase();
        switch (tipo == null ? "" : tipo) {
            case "IP" -> {
                valor = IpCliente.normalizar(valor);
                if (!IpCliente.esValida(valor)) throw new IllegalArgumentException("La IP no es válida.");
                if (IpCliente.esLoopback(valor)) throw new IllegalArgumentException("La IP local del servidor no puede ser un indicador.");
            }
            case "DOMINIO" -> {
                if (!valor.matches("^(?=.{4,150}$)([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}$"))
                    throw new IllegalArgumentException("El dominio no es válido. Ejemplo: correo-falso.com");
            }
            case "CUENTA" -> {
                if (valor.length() < 3 || valor.length() > 150 || valor.contains(" "))
                    throw new IllegalArgumentException("La cuenta no es válida.");
            }
            default -> throw new IllegalArgumentException("Tipo de indicador no válido.");
        }
        if (origen == null || origen.isBlank()) throw new IllegalArgumentException("Indica el origen del indicador.");
        try {
            jdbc.update("""
                    INSERT INTO seguridad.siem_indicador (tipo, valor, origen, descripcion, fecha_registro, id_usuario) VALUES (?, ?, ?, ?, ?, ?)
                    """, tipo, valor, limitar(origen, 150), limitar(descripcion, 300), SiemEventoService.ahora(), idUsuario);
        } catch (DuplicateKeyException ex) {
            throw new IllegalArgumentException("Ese indicador ya está registrado.");
        }
        eventos.registrar(SiemEventoDTO.builder().fuente(SiemEventoDTO.INTELIGENCIA).codigo("IOC_REGISTRADO").accion("Indicador registrado")
                .host(SiemEventoService.HOST).cuenta(correo).idUsuario(idUsuario).resultado(SiemEventoDTO.EXITOSO)
                .detalle(tipo + " " + valor + " (" + origen.trim() + ")").build());
    }

    public void cambiarIndicador(Long id, boolean activo, Long idUsuario, String correo) {
        Map<String, Object> i = fila("SELECT tipo, valor FROM seguridad.siem_indicador WHERE id_indicador = ? AND id_turno IS NULL", "El indicador no existe.", id);
        jdbc.update("UPDATE seguridad.siem_indicador SET activo = ? WHERE id_indicador = ?", activo, id);
        registrarConfig(correo, idUsuario, "Indicador " + (activo ? "activado" : "desactivado"), i.get("tipo") + " " + i.get("valor"));
    }

    public void eliminarIndicador(Long id, Long idUsuario, String correo) {
        Map<String, Object> i = fila("SELECT tipo, valor FROM seguridad.siem_indicador WHERE id_indicador = ? AND id_turno IS NULL", "El indicador no existe.", id);
        jdbc.update("DELETE FROM seguridad.siem_indicador WHERE id_indicador = ?", id);
        registrarConfig(correo, idUsuario, "Indicador eliminado", i.get("tipo") + " " + i.get("valor"));
    }

    private static String limitar(String s, int max) {
        if (s == null) return null;
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    // ------------------------------------------------------------------
    // Incidentes
    // ------------------------------------------------------------------

    private static final String SQL_INCIDENTE = """
            SELECT i.id_incidente, i.codigo, i.titulo, i.severidad, i.estado, i.descripcion, i.datos_personales, i.lecciones,
                   i.fecha_declaracion, i.fecha_cierre, i.id_usuario_afectado, i.id_turno, af.correo AS cuenta_afectada,
                   af.estado_validacion AS estado_cuenta, trim(concat_ws(' ', d.nombre, d.apellido)) AS declarado_por,
                   (SELECT count(*) FROM seguridad.siem_alerta a WHERE a.id_incidente = i.id_incidente) AS total_alertas
            FROM seguridad.siem_incidente i
            LEFT JOIN usuarios.usuario af ON af.id_usuario = i.id_usuario_afectado
            LEFT JOIN usuarios.usuario d ON d.id_usuario = i.id_usuario_declara
            """;

    public List<Map<String, Object>> incidentes(Long idTurno) {
        return filas(SQL_INCIDENTE + " WHERE i.id_turno IS NOT DISTINCT FROM ?::bigint ORDER BY (i.estado = 'CERRADO'), i.id_incidente DESC LIMIT 200", idTurno);
    }

    public Map<String, Object> incidente(Long id) {
        Map<String, Object> i = fila(SQL_INCIDENTE + " WHERE i.id_incidente = ?", "El incidente no existe.", id);
        i.put("alertas", filas(SQL_ALERTA + " WHERE a.id_incidente = ? ORDER BY a.id_alerta", id));
        i.put("bitacora", filas("""
                SELECT b.id_bitacora, b.fecha_hora, b.fase, b.accion, b.detalle, trim(concat_ws(' ', u.nombre, u.apellido)) AS usuario
                FROM seguridad.siem_incidente_bitacora b LEFT JOIN usuarios.usuario u ON u.id_usuario = b.id_usuario
                WHERE b.id_incidente = ? ORDER BY b.fecha_hora DESC, b.id_bitacora DESC
                """, id));
        i.put("ips", jdbc.queryForList("""
                SELECT DISTINCT e.ip FROM seguridad.siem_alerta a
                JOIN seguridad.siem_alerta_evento ae ON ae.id_alerta = a.id_alerta
                JOIN seguridad.siem_evento e ON e.id_evento = ae.id_evento
                WHERE a.id_incidente = ? AND e.ip IS NOT NULL AND e.ip <> '' ORDER BY 1
                """, String.class, id));
        return i;
    }

    @Transactional
    public Map<String, Object> cambiarEstadoIncidente(Long id, String estado, String detalle, Long idUsuario) {
        if (!FASES.contains(estado)) throw new IllegalArgumentException("Estado no válido.");
        Map<String, Object> i = fila("SELECT estado FROM seguridad.siem_incidente WHERE id_incidente = ? FOR UPDATE", "El incidente no existe.", id);
        if (FASES.indexOf(estado) <= FASES.indexOf((String) i.get("estado"))) {
            throw new IllegalArgumentException("El incidente solo puede avanzar de fase.");
        }
        boolean cierra = "CERRADO".equals(estado);
        if (cierra && (detalle == null || detalle.isBlank())) {
            throw new IllegalArgumentException("Escribe las lecciones aprendidas para cerrar el incidente.");
        }
        jdbc.update("UPDATE seguridad.siem_incidente SET estado = ?, fecha_cierre = ?, lecciones = COALESCE(?, lecciones) WHERE id_incidente = ?",
                estado, cierra ? SiemEventoService.ahora() : null, cierra ? detalle : null, id);
        bitacora(id, estado, cierra ? "Incidente cerrado" : "Cambio de fase", detalle, idUsuario);
        return incidente(id);
    }

    /** Respuesta al incidente. En la simulación solo se documenta: nunca toca cuentas ni IP reales. */
    @Transactional
    public Map<String, Object> accionIncidente(Long id, String accion, String ip, Integer horas, String detalle, Long idUsuario, String ipSolicitante) {
        Map<String, Object> i = fila(SQL_INCIDENTE + " WHERE i.id_incidente = ?", "El incidente no existe.", id);
        if ("CERRADO".equals(i.get("estado"))) throw new IllegalArgumentException("El incidente está cerrado.");
        boolean simulado = i.get("idTurno") != null;
        Long afectado = (Long) i.get("idUsuarioAfectado");
        String fase = (String) i.get("estado");

        switch (accion == null ? "" : accion) {
            case "NOTA" -> {
                if (detalle == null || detalle.isBlank()) throw new IllegalArgumentException("Escribe la nota.");
                bitacora(id, fase, "Nota", detalle, idUsuario);
            }
            case "BLOQUEAR_IP" -> {
                String v = IpCliente.normalizar(ip);
                if (!simulado) ips.bloquear(v, "Incidente " + i.get("codigo"), horas, id, idUsuario, ipSolicitante);
                bitacora(id, fase, simulado ? "IP bloqueada (simulado)" : "IP bloqueada", v + (horas != null && horas > 0 ? " por " + horas + " h" : " sin vencimiento"), idUsuario);
            }
            case "CERRAR_SESIONES" -> {
                int n = 0;
                if (!simulado) {
                    exigirAfectado(afectado);
                    n = cerrarSesiones(afectado);
                }
                bitacora(id, fase, simulado ? "Sesiones cerradas (simulado)" : "Sesiones cerradas", simulado ? null : n + " sesión(es) finalizada(s)", idUsuario);
            }
            case "SUSPENDER_CUENTA" -> {
                if (!simulado) {
                    exigirAfectado(afectado);
                    if (afectado.equals(idUsuario)) throw new IllegalArgumentException("No puedes suspender tu propia cuenta.");
                    jdbc.update("UPDATE usuarios.usuario SET estado_validacion = 'Bloqueado' WHERE id_usuario = ?", afectado);
                    cerrarSesiones(afectado);
                }
                bitacora(id, fase, simulado ? "Cuenta suspendida (simulado)" : "Cuenta suspendida", (String) i.get("cuentaAfectada"), idUsuario);
            }
            case "REACTIVAR_CUENTA" -> {
                if (!simulado) {
                    exigirAfectado(afectado);
                    jdbc.update("UPDATE usuarios.usuario SET estado_validacion = 'Activo' WHERE id_usuario = ? AND estado_validacion = 'Bloqueado'", afectado);
                }
                bitacora(id, fase, simulado ? "Cuenta reactivada (simulado)" : "Cuenta reactivada", (String) i.get("cuentaAfectada"), idUsuario);
            }
            default -> throw new IllegalArgumentException("Acción no válida.");
        }
        return incidente(id);
    }

    private static void exigirAfectado(Long afectado) {
        if (afectado == null) throw new IllegalArgumentException("El incidente no tiene una cuenta registrada asociada.");
    }

    private int cerrarSesiones(Long idUsuario) {
        return jdbc.update("""
                UPDATE seguridad.sesiones SET accion = 'CERRADA', fecha_cierre = now()
                WHERE accion = 'ACTIVA' AND id_seguridad IN (SELECT id_seguridad FROM seguridad.seguridad WHERE id_usuario = ?)
                """, idUsuario);
    }

    private void bitacora(Long idIncidente, String fase, String accion, String detalle, Long idUsuario) {
        jdbc.update("INSERT INTO seguridad.siem_incidente_bitacora (id_incidente, fecha_hora, fase, accion, detalle, id_usuario) VALUES (?, ?, ?, ?, ?, ?)",
                idIncidente, SiemEventoService.ahora(), fase, accion, limitar(detalle, 1000), idUsuario);
    }

    public List<Map<String, Object>> ipsBloqueadas() {
        return filas("""
                SELECT b.id_bloqueo, b.ip, b.motivo, b.fecha_bloqueo, b.fecha_expira, i.codigo AS incidente, trim(concat_ws(' ', u.nombre, u.apellido)) AS usuario
                FROM seguridad.siem_ip_bloqueada b
                LEFT JOIN seguridad.siem_incidente i ON i.id_incidente = b.id_incidente
                LEFT JOIN usuarios.usuario u ON u.id_usuario = b.id_usuario
                WHERE b.activa ORDER BY b.id_bloqueo DESC
                """);
    }

    // ------------------------------------------------------------------
    // Informe
    // ------------------------------------------------------------------

    public Map<String, Object> informe(Long idTurno, int horas) {
        LocalDateTime desde = inicio(idTurno, horas);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("resumen", resumen(idTurno, horas));
        m.put("porRegla", filas("""
                SELECT r.codigo, r.nombre, r.severidad, count(a.id_alerta) AS alertas,
                       count(a.id_alerta) FILTER (WHERE a.estado = 'INCIDENTE') AS incidentes,
                       count(a.id_alerta) FILTER (WHERE a.estado = 'CERRADA') AS cerradas,
                       count(a.id_alerta) FILTER (WHERE a.estado = 'ABIERTA') AS abiertas
                FROM seguridad.siem_regla r
                LEFT JOIN seguridad.siem_alerta a ON a.id_regla = r.id_regla AND a.id_turno IS NOT DISTINCT FROM ?::bigint AND a.fecha_deteccion >= ?
                GROUP BY r.id_regla ORDER BY r.id_regla
                """, idTurno, desde));
        m.put("porFuente", filas("""
                SELECT f.nombre, f.icono, count(e.id_evento) AS eventos
                FROM seguridad.siem_fuente f
                LEFT JOIN seguridad.siem_evento e ON e.id_fuente = f.id_fuente AND e.id_turno IS NOT DISTINCT FROM ?::bigint AND e.fecha_hora >= ?
                GROUP BY f.id_fuente ORDER BY f.id_fuente
                """, idTurno, desde));
        List<Map<String, Object>> sinAlerta = idTurno == null ? List.of() : filas("""
                SELECT e.fecha_hora, e.accion, e.cuenta, COALESCE(NULLIF(e.detalle, ''), e.dominio) AS detalle, e.codigo, e.dominio
                FROM seguridad.siem_evento e
                WHERE e.id_turno = ? AND e.malicioso
                  AND NOT EXISTS (SELECT 1 FROM seguridad.siem_alerta_evento ae WHERE ae.id_evento = e.id_evento)
                ORDER BY e.id_evento
                """, idTurno);
        m.put("sinAlerta", sinAlerta);
        m.put("lecciones", idTurno == null ? leccionesReales(desde) : leccionesTurno(idTurno, sinAlerta));
        return m;
    }

    private List<String> leccionesTurno(Long idTurno, List<Map<String, Object>> sinAlerta) {
        List<String> l = new ArrayList<>();
        Boolean fpR4 = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM seguridad.siem_alerta a JOIN seguridad.siem_regla r ON r.id_regla = a.id_regla
                  WHERE a.id_turno = ? AND r.codigo = 'R4' AND NOT EXISTS (SELECT 1 FROM seguridad.siem_alerta_evento ae
                    JOIN seguridad.siem_evento e ON e.id_evento = ae.id_evento WHERE ae.id_alerta = a.id_alerta AND e.malicioso))
                """, Boolean.class, idTurno);
        if (Boolean.TRUE.equals(fpR4)) l.add("La exportación del respaldo programado generó un falso positivo: aplica la excepción aprobada para la cuenta de servicio en lugar de subir el umbral.");
        if (hay(sinAlerta, "EXPORTACION")) l.add("La exportación de datos personales quedó sin alerta: revisa el umbral de R4 o si la regla está activa.");
        if (hay(sinAlerta, "CAMBIO_CREDENCIAL")) l.add("El cambio de datos de recuperación tras un acceso sospechoso quedó sin alerta: mantén activas R7 y las reglas de acceso (R1, R2, R3, R5).");
        if (hay(sinAlerta, "LOGIN")) l.add("Hubo inicios de sesión maliciosos sin alerta: revisa R1, R2 y R3.");
        if (sinAlerta.stream().anyMatch(e -> e.get("dominio") != null)) l.add("Hubo eventos con indicadores de compromiso sin alerta: mantén R5 activa y la lista de IoC actualizada.");
        Integer abiertas = jdbc.queryForObject("SELECT count(*) FROM seguridad.siem_alerta WHERE id_turno = ? AND estado = 'ABIERTA'", Integer.class, idTurno);
        if (abiertas != null && abiertas > 0) l.add("Quedaron alertas abiertas: un triaje pendiente retrasa la declaración y la contención.");
        Integer malas = jdbc.queryForObject("""
                SELECT count(*) FROM seguridad.siem_alerta a WHERE a.id_turno = ? AND a.estado <> 'ABIERTA'
                  AND (a.estado = 'INCIDENTE') <> EXISTS (SELECT 1 FROM seguridad.siem_alerta_evento ae
                    JOIN seguridad.siem_evento e ON e.id_evento = ae.id_evento WHERE ae.id_alerta = a.id_alerta AND e.malicioso)
                """, Integer.class, idTurno);
        if (malas != null && malas > 0) l.add("Hubo " + malas + " decisión(es) de triaje incorrecta(s): revisa las preguntas de triaje y el contexto antes de decidir.");
        if (l.isEmpty()) l.add("Turno bien gestionado: las reglas detectaron la actividad maliciosa y el triaje separó incidentes de falsos positivos.");
        return l;
    }

    private List<String> leccionesReales(LocalDateTime desde) {
        List<String> l = new ArrayList<>();
        jdbc.query("SELECT codigo, nombre FROM seguridad.siem_regla WHERE NOT activa ORDER BY id_regla", rs -> {
            l.add("La regla " + rs.getString(1) + " (" + rs.getString(2) + ") está inactiva: esa actividad no se detecta.");
        });
        jdbc.query("""
                SELECT r.codigo, r.nombre, count(*) FROM seguridad.siem_alerta a JOIN seguridad.siem_regla r ON r.id_regla = a.id_regla
                WHERE a.id_turno IS NULL AND a.fecha_deteccion >= ? AND a.motivo_cierre = 'FALSO_POSITIVO'
                GROUP BY r.id_regla HAVING count(*) >= 3 ORDER BY r.id_regla
                """, rs -> {
            l.add(rs.getString(1) + " (" + rs.getString(2) + ") acumuló " + rs.getInt(3) + " falsos positivos: ajusta su umbral o aplica una excepción.");
        }, desde);
        Integer abiertas = jdbc.queryForObject("SELECT count(*) FROM seguridad.siem_alerta WHERE id_turno IS NULL AND estado = 'ABIERTA'", Integer.class);
        if (abiertas != null && abiertas > 0) l.add("Hay " + abiertas + " alerta(s) sin triaje: un triaje pendiente retrasa la declaración y la contención.");
        Integer ioc = jdbc.queryForObject("SELECT count(*) FROM seguridad.siem_indicador WHERE id_turno IS NULL AND activo", Integer.class);
        if (ioc != null && ioc == 0) l.add("No hay indicadores de compromiso cargados: R5 no puede detectar amenazas conocidas.");
        if (l.isEmpty()) l.add("Reglas activas, triaje al día e indicadores cargados: no hay ajustes pendientes.");
        return l;
    }

    private static boolean hay(List<Map<String, Object>> evs, String codigo) {
        return evs.stream().anyMatch(e -> codigo.equals(e.get("codigo")));
    }

    private List<?> leerLista(String texto) {
        try {
            return json.readValue(texto, List.class);
        } catch (Exception ex) {
            return List.of();
        }
    }
}
