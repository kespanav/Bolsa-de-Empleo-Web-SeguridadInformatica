package com.example.demo.controller;

import com.example.demo.config.IpCliente;
import com.example.demo.service.SiemEscenarios;
import com.example.demo.service.SiemEventoService;
import com.example.demo.service.SiemIpBloqueadaService;
import com.example.demo.service.SiemService;
import com.example.demo.service.SiemSimulacionService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * API del SIEM. El acceso general lo limita SecurityConfig (Administrador o permiso USERS);
 * cambiar la configuración real o ejecutar contención exige el rol Administrador.
 */
@RestController
@RequestMapping("/api/siem")
@RequiredArgsConstructor
public class SiemController {

    public record DecisionRequest(String decision, String motivo, String notas, Long idIncidente) {
    }

    public record ReglaRequest(boolean activa, Integer umbral, boolean excepcionActiva) {
    }

    public record IndicadorRequest(String tipo, String valor, String origen, String descripcion) {
    }

    public record EstadoRequest(String estado, String detalle) {
    }

    public record AccionRequest(String accion, String ip, Integer horas, String detalle) {
    }

    public record BloqueoRequest(String ip, String motivo, Integer horas) {
    }

    private final SiemService siem;
    private final SiemSimulacionService simulacion;
    private final SiemEscenarios escenarios;
    private final SiemIpBloqueadaService ips;
    private final SiemEventoService eventos;

    // ---------------- Monitoreo ----------------

    @GetMapping("/resumen")
    public Map<String, Object> resumen(@RequestParam(required = false) Long turno, @RequestParam(defaultValue = "24") int horas, Authentication a) {
        validarTurno(turno, a);
        return siem.resumen(turno, horas);
    }

    @GetMapping("/fuentes")
    public List<Map<String, Object>> fuentes() {
        return siem.fuentes();
    }

    @GetMapping("/eventos")
    public Map<String, Object> eventos(@RequestParam(required = false) Long turno, @RequestParam(defaultValue = "24") int horas,
                                       @RequestParam(required = false) String fuente, @RequestParam(required = false) String q,
                                       @RequestParam(defaultValue = "1") int pagina, @RequestParam(defaultValue = "50") int tam, Authentication a) {
        validarTurno(turno, a);
        return siem.eventos(turno, horas, fuente, q, pagina, tam);
    }

    @GetMapping("/eventos/exportar")
    public Map<String, Object> exportar(@RequestParam(required = false) Long turno, @RequestParam(defaultValue = "24") int horas,
                                        @RequestParam(required = false) String fuente, @RequestParam(required = false) String q,
                                        Authentication a, HttpServletRequest request) {
        validarTurno(turno, a);
        Map<String, Object> r = siem.eventos(turno, horas, fuente, q, 1, 5000);
        if (turno == null) eventos.exportacion(request, "eventos del SIEM", ((List<?>) r.get("eventos")).size(), true);
        return r;
    }

    @GetMapping("/informe")
    public Map<String, Object> informe(@RequestParam(required = false) Long turno, @RequestParam(defaultValue = "24") int horas, Authentication a) {
        validarTurno(turno, a);
        return siem.informe(turno, horas);
    }

    // ---------------- Alertas ----------------

    @GetMapping("/alertas")
    public List<Map<String, Object>> alertas(@RequestParam(required = false) Long turno, Authentication a) {
        validarTurno(turno, a);
        return siem.alertas(turno);
    }

    @GetMapping("/alertas/{id}")
    public Map<String, Object> alerta(@PathVariable Long id, Authentication a) {
        Map<String, Object> al = siem.alerta(id);
        validarTurno((Long) al.get("idTurno"), a);
        return al;
    }

    @PostMapping("/alertas/{id}/decision")
    public Map<String, Object> decidir(@PathVariable Long id, @RequestBody DecisionRequest d, Authentication a) {
        alerta(id, a);
        return siem.decidir(id, d.decision(), d.motivo(), d.notas(), d.idIncidente(), usuario(a));
    }

    @PostMapping("/alertas/{id}/reabrir")
    public Map<String, Object> reabrir(@PathVariable Long id, Authentication a) {
        alerta(id, a);
        return siem.reabrir(id);
    }

    // ---------------- Reglas ----------------

    @GetMapping("/reglas")
    public List<Map<String, Object>> reglas(@RequestParam(required = false) Long turno, Authentication a) {
        validarTurno(turno, a);
        return siem.reglas(turno);
    }

    @PutMapping("/reglas/{id}")
    public List<Map<String, Object>> actualizarRegla(@PathVariable int id, @RequestParam(required = false) Long turno,
                                                     @RequestBody ReglaRequest r, Authentication a) {
        if (turno == null) exigirAdmin(a);
        validarTurno(turno, a);
        siem.actualizarRegla(id, turno, r.activa(), r.umbral(), r.excepcionActiva(), usuario(a), a.getName());
        return siem.reglas(turno);
    }

    // ---------------- Indicadores ----------------

    @GetMapping("/indicadores")
    public List<Map<String, Object>> indicadores(@RequestParam(required = false) Long turno, Authentication a) {
        validarTurno(turno, a);
        return siem.indicadores(turno);
    }

    @PostMapping("/indicadores")
    public List<Map<String, Object>> crearIndicador(@RequestBody IndicadorRequest i, Authentication a) {
        exigirAdmin(a);
        siem.crearIndicador(i.tipo(), i.valor(), i.origen(), i.descripcion(), usuario(a), a.getName());
        return siem.indicadores(null);
    }

    @PutMapping("/indicadores/{id}/activo")
    public List<Map<String, Object>> cambiarIndicador(@PathVariable Long id, @RequestParam boolean valor, Authentication a) {
        exigirAdmin(a);
        siem.cambiarIndicador(id, valor, usuario(a), a.getName());
        return siem.indicadores(null);
    }

    @DeleteMapping("/indicadores/{id}")
    public List<Map<String, Object>> eliminarIndicador(@PathVariable Long id, Authentication a) {
        exigirAdmin(a);
        siem.eliminarIndicador(id, usuario(a), a.getName());
        return siem.indicadores(null);
    }

    // ---------------- Incidentes ----------------

    @GetMapping("/incidentes")
    public List<Map<String, Object>> incidentes(@RequestParam(required = false) Long turno, Authentication a) {
        validarTurno(turno, a);
        return siem.incidentes(turno);
    }

    @GetMapping("/incidentes/{id}")
    public Map<String, Object> incidente(@PathVariable Long id, Authentication a) {
        Map<String, Object> i = siem.incidente(id);
        validarTurno((Long) i.get("idTurno"), a);
        return i;
    }

    @PostMapping("/incidentes/{id}/estado")
    public Map<String, Object> estado(@PathVariable Long id, @RequestBody EstadoRequest e, Authentication a) {
        incidente(id, a);
        return siem.cambiarEstadoIncidente(id, e.estado(), e.detalle(), usuario(a));
    }

    @PostMapping("/incidentes/{id}/accion")
    public Map<String, Object> accion(@PathVariable Long id, @RequestBody AccionRequest r, Authentication a, HttpServletRequest request) {
        Map<String, Object> i = incidente(id, a);
        if (i.get("idTurno") == null && !"NOTA".equals(r.accion())) exigirAdmin(a);
        return siem.accionIncidente(id, r.accion(), r.ip(), r.horas(), r.detalle(), usuario(a), IpCliente.obtener(request));
    }

    @GetMapping("/ips-bloqueadas")
    public List<Map<String, Object>> ipsBloqueadas() {
        return siem.ipsBloqueadas();
    }

    @PostMapping("/ips-bloqueadas")
    public List<Map<String, Object>> bloquearIp(@RequestBody BloqueoRequest b, Authentication a, HttpServletRequest request) {
        exigirAdmin(a);
        if (b.motivo() == null || b.motivo().isBlank() || b.motivo().length() > 250) throw new IllegalArgumentException("Indica el motivo del bloqueo.");
        ips.bloquear(b.ip(), b.motivo().trim(), b.horas(), null, usuario(a), IpCliente.obtener(request));
        return siem.ipsBloqueadas();
    }

    @DeleteMapping("/ips-bloqueadas/{id}")
    public List<Map<String, Object>> desbloquear(@PathVariable Long id, Authentication a) {
        exigirAdmin(a);
        ips.desbloquear(id);
        return siem.ipsBloqueadas();
    }

    // ---------------- Simulación ----------------

    @GetMapping("/simulacion/escenarios")
    public List<SiemEscenarios.Escenario> escenarios() {
        return escenarios.lista();
    }

    @GetMapping("/simulacion/actual")
    public ResponseEntity<Map<String, Object>> actual(Authentication a) {
        Map<String, Object> t = simulacion.actual(usuario(a));
        return t == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(t);
    }

    @PostMapping("/simulacion/iniciar")
    public Map<String, Object> iniciar(@RequestParam String escenario, Authentication a) {
        return simulacion.iniciar(escenario, usuario(a));
    }

    @PostMapping("/simulacion/{id}/avanzar")
    public Map<String, Object> avanzar(@PathVariable Long id, @RequestParam(defaultValue = "1") int pasos, Authentication a) {
        return simulacion.avanzar(id, pasos, usuario(a));
    }

    @PostMapping("/simulacion/{id}/cerrar")
    public Map<String, Object> cerrar(@PathVariable Long id, Authentication a) {
        return simulacion.cerrar(id, usuario(a));
    }

    @DeleteMapping("/simulacion/{id}")
    public ResponseEntity<Void> descartar(@PathVariable Long id, Authentication a) {
        simulacion.descartar(id, usuario(a));
        return ResponseEntity.noContent().build();
    }

    // ---------------- Apoyo ----------------

    private Long usuario(Authentication a) {
        return siem.idUsuario(a.getName());
    }

    private void validarTurno(Long turno, Authentication a) {
        if (turno != null) simulacion.exigirPropio(turno, usuario(a));
    }

    private static void exigirAdmin(Authentication a) {
        boolean admin = a != null && a.getAuthorities().stream().anyMatch(g -> "ROLE_ADMINISTRADOR".equals(g.getAuthority()));
        if (!admin) throw new SecurityException("Solo el Administrador puede realizar esta acción.");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalido(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> noExiste(NoSuchElementException e) {
        return ResponseEntity.status(404).body(Map.of("error", String.valueOf(e.getMessage())));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, String>> sinPermiso(SecurityException e) {
        return ResponseEntity.status(403).body(Map.of("error", String.valueOf(e.getMessage())));
    }
}
