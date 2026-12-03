package com.example.demo.service;

import com.example.demo.config.IpCliente;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/** Lista de IP bloqueadas. Se mantiene en memoria para no consultar la BD en cada petición. */
@Service
@RequiredArgsConstructor
@Slf4j
public class SiemIpBloqueadaService {

    private final JdbcTemplate jdbc;
    private volatile Map<String, LocalDateTime> bloqueadas = Map.of();

    public boolean estaBloqueada(String ip) {
        Map<String, LocalDateTime> actual = bloqueadas;
        if (!actual.containsKey(ip)) return false;
        LocalDateTime expira = actual.get(ip);
        return expira == null || SiemEventoService.ahora().isBefore(expira);
    }

    @Scheduled(fixedDelay = 30000, initialDelay = 5000)
    public void recargar() {
        try {
            jdbc.update("UPDATE seguridad.siem_ip_bloqueada SET activa = false WHERE activa AND fecha_expira <= ?", SiemEventoService.ahora());
            Map<String, LocalDateTime> m = new HashMap<>();
            jdbc.query("SELECT ip, fecha_expira FROM seguridad.siem_ip_bloqueada WHERE activa", rs -> {
                m.put(rs.getString(1), rs.getTimestamp(2) != null ? rs.getTimestamp(2).toLocalDateTime() : null);
            });
            bloqueadas = m;
        } catch (Exception ex) {
            log.debug("SIEM: lista de IP no disponible: {}", ex.getMessage());
        }
    }

    public void bloquear(String ipCruda, String motivo, Integer horas, Long idIncidente, Long idUsuario, String ipSolicitante) {
        String ip = IpCliente.normalizar(ipCruda);
        if (!IpCliente.esValida(ip)) throw new IllegalArgumentException("La IP indicada no es válida.");
        if (IpCliente.esLoopback(ip)) throw new IllegalArgumentException("No se puede bloquear la IP local del servidor.");
        if (ip.equals(ipSolicitante)) throw new IllegalArgumentException("No puedes bloquear tu propia IP.");
        LocalDateTime ahora = SiemEventoService.ahora();
        LocalDateTime expira = horas != null && horas > 0 ? ahora.plusHours(Math.min(horas, 24 * 365)) : null;
        jdbc.update("""
                INSERT INTO seguridad.siem_ip_bloqueada (ip, motivo, fecha_bloqueo, fecha_expira, id_incidente, id_usuario)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (ip) WHERE activa DO UPDATE SET motivo = EXCLUDED.motivo, fecha_expira = EXCLUDED.fecha_expira
                """, ip, motivo, ahora, expira, idIncidente, idUsuario);
        recargar();
    }

    public void desbloquear(Long idBloqueo) {
        jdbc.update("UPDATE seguridad.siem_ip_bloqueada SET activa = false WHERE id_bloqueo = ?", idBloqueo);
        recargar();
    }
}
