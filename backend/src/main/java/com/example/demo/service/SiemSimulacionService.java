package com.example.demo.service;

import com.example.demo.dto.SiemEventoDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/** Turnos de práctica: 100 pasos de 30 segundos simulados, evaluados por el mismo motor del SIEM. */
@Service
@RequiredArgsConstructor
public class SiemSimulacionService {

    private static final int SEGUNDOS_PASO = 30;

    private final JdbcTemplate jdbc;
    private final SiemEscenarios escenarios;
    private final SiemEventoService eventos;
    private final SiemMotorService motor;

    /** Inicia un turno nuevo; el anterior del mismo usuario se descarta (equivale a "Reiniciar"). */
    @Transactional
    public Map<String, Object> iniciar(String escenario, Long idUsuario) {
        SiemEscenarios.Escenario e = escenarios.buscar(escenario);
        jdbc.update("DELETE FROM seguridad.siem_turno WHERE id_usuario IS NOT DISTINCT FROM ?::bigint", idUsuario);
        LocalDateTime ahora = SiemEventoService.ahora();
        Long id = jdbc.queryForObject("""
                INSERT INTO seguridad.siem_turno (escenario, nombre, fecha_base, fecha_creacion, id_usuario)
                VALUES (?, ?, ?, ?, ?) RETURNING id_turno
                """, Long.class, e.codigo(), e.nombre(), ahora.truncatedTo(ChronoUnit.MINUTES), ahora, idUsuario);
        jdbc.update("""
                INSERT INTO seguridad.siem_turno_regla (id_turno, id_regla, activa, umbral, excepcion_activa)
                SELECT ?, id_regla, true,
                       CASE codigo WHEN 'R1' THEN 5 WHEN 'R2' THEN 3 WHEN 'R4' THEN 300 ELSE umbral END, false
                FROM seguridad.siem_regla
                """, id);
        escenarios.indicadoresIniciales(escenario).forEach(i -> guardarIndicador(id, i, ahora));
        return turno(id, idUsuario);
    }

    @Transactional
    public Map<String, Object> avanzar(Long idTurno, int pasos, Long idUsuario) {
        Map<String, Object> t = turno(idTurno, idUsuario);
        if (!"EN_CURSO".equals(t.get("estado"))) throw new IllegalArgumentException("El turno ya está cerrado.");
        jdbc.queryForList("SELECT id_turno FROM seguridad.siem_turno WHERE id_turno = ? FOR UPDATE", Long.class, idTurno);

        int tick = jdbc.queryForObject("SELECT tick FROM seguridad.siem_turno WHERE id_turno = ?", Integer.class, idTurno);
        int total = (Integer) t.get("totalTicks");
        LocalDateTime base = LocalDateTime.parse((String) t.get("fechaBase"));
        Map<String, SiemMotorService.Regla> reglas = motor.reglas(idTurno);

        for (int k = 0; k < Math.max(1, Math.min(pasos, 20)) && tick < total; k++) {
            tick++;
            LocalDateTime hora = base.plusSeconds((long) tick * SEGUNDOS_PASO);
            SiemEscenarios.Paso paso = escenarios.paso((String) t.get("escenario"), tick);
            paso.indicadores().forEach(i -> guardarIndicador(idTurno, i, hora));
            for (SiemEventoDTO ev : paso.eventos()) {
                ev.setIdTurno(idTurno);
                ev.setFechaHora(hora);
                ev.setProcesado(true);
                eventos.insertar(ev);
                motor.correlacionar(ev, reglas);
            }
        }
        jdbc.update("UPDATE seguridad.siem_turno SET tick = ? WHERE id_turno = ?", tick, idTurno);
        if (tick >= total) cerrar(idTurno, idUsuario);
        return turno(idTurno, idUsuario);
    }

    public Map<String, Object> cerrar(Long idTurno, Long idUsuario) {
        turno(idTurno, idUsuario);
        jdbc.update("UPDATE seguridad.siem_turno SET estado = 'CERRADO', fecha_cierre = ? WHERE id_turno = ? AND estado = 'EN_CURSO'",
                SiemEventoService.ahora(), idTurno);
        return turno(idTurno, idUsuario);
    }

    public void descartar(Long idTurno, Long idUsuario) {
        turno(idTurno, idUsuario);
        jdbc.update("DELETE FROM seguridad.siem_turno WHERE id_turno = ?", idTurno);
    }

    public Map<String, Object> actual(Long idUsuario) {
        List<Long> l = jdbc.queryForList("""
                SELECT id_turno FROM seguridad.siem_turno WHERE id_usuario IS NOT DISTINCT FROM ?::bigint ORDER BY id_turno DESC LIMIT 1
                """, Long.class, idUsuario);
        return l.isEmpty() ? null : turno(l.get(0), idUsuario);
    }

    /** Un turno solo lo puede ver y manejar quien lo creó. */
    public void exigirPropio(Long idTurno, Long idUsuario) {
        turno(idTurno, idUsuario);
    }

    private Map<String, Object> turno(Long id, Long idUsuario) {
        List<Map<String, Object>> l = jdbc.query("""
                SELECT * FROM seguridad.siem_turno WHERE id_turno = ? AND id_usuario IS NOT DISTINCT FROM ?::bigint
                """, (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            int tick = rs.getInt("tick");
            LocalDateTime base = rs.getTimestamp("fecha_base").toLocalDateTime();
            m.put("idTurno", rs.getLong("id_turno"));
            m.put("escenario", rs.getString("escenario"));
            m.put("nombre", rs.getString("nombre"));
            m.put("estado", rs.getString("estado"));
            m.put("tick", tick);
            m.put("totalTicks", rs.getInt("total_ticks"));
            m.put("minuto", tick * SEGUNDOS_PASO / 60);
            m.put("totalMinutos", rs.getInt("total_ticks") * SEGUNDOS_PASO / 60);
            m.put("fechaBase", base.toString());
            m.put("hora", base.plusSeconds((long) tick * SEGUNDOS_PASO).toString());
            return m;
        }, id, idUsuario);
        if (l.isEmpty()) throw new NoSuchElementException("El turno de simulación no existe.");
        return l.get(0);
    }

    private void guardarIndicador(Long idTurno, SiemEscenarios.Ioc i, LocalDateTime fecha) {
        jdbc.update("""
                INSERT INTO seguridad.siem_indicador (tipo, valor, origen, fecha_registro, id_turno) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT DO NOTHING
                """, i.tipo(), i.valor(), i.origen(), fecha, idTurno);
    }
}
