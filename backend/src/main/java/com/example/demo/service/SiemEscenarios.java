package com.example.demo.service;

import com.example.demo.dto.SiemEventoDTO;
import com.example.demo.dto.SiemEventoDTO.SiemEventoDTOBuilder;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Escenarios del simulador SIEM de clase, adaptados a la bolsa de empleo. Los datos son ficticios:
 * IP de rangos reservados para documentación y dominios .example.
 */
@Component
public class SiemEscenarios {

    public record Escenario(String codigo, String nombre, String descripcion) {
    }

    public record Ioc(String tipo, String valor, String origen) {
    }

    /** Eventos de un paso y los indicadores que llegan en ese momento. */
    public record Paso(List<SiemEventoDTO> eventos, List<Ioc> indicadores) {
    }

    private record Cuenta(String rol, boolean privilegiada, boolean servicio, boolean deshabilitada) {
    }

    private static final List<Escenario> ESCENARIOS = List.of(
            new Escenario("s1", "Credencial privilegiada comprometida", "Un atacante adivina la clave de un gerente y extrae hojas de vida."),
            new Escenario("s2", "Campaña de phishing con aviso del CSIRT", "Llegan correos con un dominio falso y una postulante cae en el engaño."),
            new Escenario("s3", "Turno normal sin incidentes", "Solo hay errores y tareas legítimas: evita declarar falsos incidentes."));

    private static final Map<String, Cuenta> CUENTAS = Map.ofEntries(
            Map.entry("e.perez", new Cuenta("Postulante", false, false, false)),
            Map.entry("m.lopez", new Cuenta("Postulante", false, false, false)),
            Map.entry("j.vera", new Cuenta("Postulante", false, false, false)),
            Map.entry("a.mora", new Cuenta("Postulante", false, false, false)),
            Map.entry("c.ruiz", new Cuenta("Postulante", false, false, false)),
            Map.entry("k.rios", new Cuenta("Postulante", false, false, false)),
            Map.entry("p.zambrano", new Cuenta("Postulante", false, false, false)),
            Map.entry("d.torres", new Cuenta("Empresa", false, false, false)),
            Map.entry("l.salas", new Cuenta("Empresa", false, false, false)),
            Map.entry("r.intriago", new Cuenta("Empresa", false, false, false)),
            Map.entry("ger.cedeno", new Cuenta("Gerente con privilegios elevados", true, false, false)),
            Map.entry("adm.portal", new Cuenta("Administrador del portal", true, false, false)),
            Map.entry("svc-respaldo", new Cuenta("Cuenta de servicio de respaldos (documentada)", true, true, false)),
            Map.entry("ex.alvarez", new Cuenta("Cuenta deshabilitada de una empresa dada de baja", false, false, true)));

    private static final Map<String, String> NOTAS = Map.of(
            "olvido", "e.perez olvidó su contraseña: los fallos y el éxito vienen del mismo equipo del campus y sin otros indicios.",
            "ataque", "Fallos repetidos desde un país no habitual contra una cuenta privilegiada, seguidos de un acceso exitoso: patrón de credencial comprometida.",
            "exfil", "La cuenta comprometida exportó hojas de vida con datos personales: además de contener, corresponde notificar al delegado de protección de datos (LOPDP).",
            "ioc", "Conexión a un dominio de la lista de IoC del CSIRT: indicador de compromiso confirmado.",
            "respaldo", "Respaldo programado y documentado de la cuenta de servicio. Mejor que subir el umbral: aplicar una excepción aprobada para esa cuenta.",
            "viaje", "El administrador está en un viaje autorizado y se verificó por un canal confiable con MFA: se cierra sin incidente y se documenta.",
            "baja", "Una empresa dada de baja intenta entrar con su cuenta antigua, sin otros indicios: se registra y se cierra sin incidente.",
            "oficina", "El reclutador escribió mal su contraseña desde su oficina y entró después: evento sin incidente.",
            "phishing", "Correos con un dominio del aviso del CSIRT: campaña de phishing activa contra la institución.",
            "cuenta", "Acceso desde la IP del aviso del CSIRT con la cuenta de una postulante que hizo clic en el enlace: cuenta comprometida.");

    private static final String[] NORMALES = {"m.lopez", "a.mora", "c.ruiz", "k.rios", "p.zambrano", "l.salas", "r.intriago"};
    private static final String[] DOMINIOS = {"aula-virtual.example", "biblioteca.example", "actualizaciones-so.example", "empleos.example"};
    private static final String FUERA = "País no habitual";

    public List<Escenario> lista() {
        return ESCENARIOS;
    }

    public Escenario buscar(String codigo) {
        return ESCENARIOS.stream().filter(e -> e.codigo().equals(codigo)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("El escenario no existe."));
    }

    public String nota(String grupo) {
        return grupo != null && NOTAS.containsKey(grupo) ? NOTAS.get(grupo)
                : "Coincidencia sin otros indicios en los registros: se documenta y se cierra.";
    }

    public List<Ioc> indicadoresIniciales(String escenario) {
        Ioc dominio = new Ioc("DOMINIO", "cdn-actualiza.example", "CSIRT nacional, aviso previo");
        return switch (escenario) {
            case "s1" -> List.of(dominio, new Ioc("IP", "198.51.100.250", "CSIRT nacional, aviso previo"));
            case "s3" -> List.of(dominio);
            default -> List.of();
        };
    }

    public Paso paso(String escenario, int t) {
        // Semilla por paso: el mismo escenario siempre produce los mismos eventos.
        List<SiemEventoDTO> evs = new ArrayList<>(ruido(new Random(escenario.hashCode() * 7919L + t * 104729L)));
        List<Ioc> ioc = new ArrayList<>();
        switch (escenario) {
            case "s1" -> s1(t, evs);
            case "s2" -> s2(t, evs, ioc);
            default -> s3(t, evs);
        }
        return new Paso(evs, ioc);
    }

    private void s1(int t, List<SiemEventoDTO> evs) {
        olvido(t, 10, evs);
        if (t >= 20 && t <= 23) {
            for (int k = 0; k < 2; k++) evs.add(login("ger.cedeno", "203.0.113.45", FUERA, false).malicioso(true).grupo("ataque").build());
        }
        if (t == 25) evs.add(login("ger.cedeno", "203.0.113.45", FUERA, true).malicioso(true).grupo("ataque").build());
        if (t == 30) evs.add(exportacion("ger.cedeno", "203.0.113.45", FUERA, "SRV-BOLSA", 480, "480 hojas de vida de postulantes (datos personales)")
                .malicioso(true).datosPersonales(true).grupo("exfil").build());
        if (t == 33) evs.add(salida("SRV-BOLSA", "", "10.20.10.5", "cdn-actualiza.example").malicioso(true).grupo("ioc").build());
        if (t == 40) evs.add(respaldo());
        if (t == 50) evs.add(login("d.torres", "198.51.100.20", "Perú", true).detalle("Feria de empleo").build());
        if (t == 58) evs.add(viaje());
        if (t == 70) evs.add(baja());
    }

    private void s2(int t, List<SiemEventoDTO> evs, List<Ioc> ioc) {
        String falso = "bolsa-uteq-login.example";
        if (t == 4) {
            evs.add(SiemEventoDTO.builder().fuente(SiemEventoDTO.INTELIGENCIA).codigo("AVISO").host("CSIRT")
                    .accion("Aviso del CSIRT nacional").detalle("Nuevos IoC: " + falso + " y 203.0.113.80").build());
            ioc.add(new Ioc("DOMINIO", falso, "CSIRT nacional, minuto 2"));
            ioc.add(new Ioc("IP", "203.0.113.80", "CSIRT nacional, minuto 2"));
        }
        if (t == 10) {
            for (String u : List.of("m.lopez", "j.vera", "d.torres", "a.mora")) {
                evs.add(base(SiemEventoDTO.CORREO, "CORREO", "Correo institucional", u, "", null, "Correo recibido con enlace")
                        .detalle("Asunto: Actualiza tu clave del portal").dominio(falso).malicioso(true).grupo("phishing").build());
            }
        }
        if (t == 15) evs.add(salida("PC-05", "j.vera", "10.20.30.25", falso).malicioso(true).grupo("phishing").build());
        if (t == 22) evs.add(login("j.vera", "203.0.113.80", FUERA, true).malicioso(true).grupo("cuenta").build());
        if (t == 26) evs.add(base(SiemEventoDTO.PORTAL, SiemEventoDTO.CAMBIO_CREDENCIAL, "SRV-BOLSA", "j.vera", "203.0.113.80", FUERA, "Cambio de datos de recuperación")
                .resultado(SiemEventoDTO.EXITOSO).detalle("Correo de recuperación modificado").malicioso(true).grupo("cuenta").build());
        oficina(t, 35, evs);
        if (t == 45) evs.add(respaldo());
    }

    private void s3(int t, List<SiemEventoDTO> evs) {
        olvido(t, 12, evs);
        oficina(t, 30, evs);
        if (t == 40) evs.add(respaldo());
        if (t == 55) evs.add(viaje());
        if (t == 70) evs.add(baja());
    }

    // ---------------- Piezas reutilizadas por los escenarios ----------------

    private void olvido(int t, int inicio, List<SiemEventoDTO> evs) {
        if (t == inicio || t == inicio + 1) {
            for (int k = 0; k < 2; k++) evs.add(login("e.perez", "10.20.30.15", "Campus", false).grupo("olvido").build());
        }
        if (t == inicio + 2) evs.add(login("e.perez", "10.20.30.15", "Campus", true).grupo("olvido").build());
    }

    private void oficina(int t, int inicio, List<SiemEventoDTO> evs) {
        int n = t == inicio ? 3 : t == inicio + 1 ? 2 : 0;
        for (int k = 0; k < n; k++) evs.add(login("d.torres", "10.20.40.8", "Campus", false).grupo("oficina").build());
        if (t == inicio + 2) evs.add(login("d.torres", "10.20.40.8", "Campus", true).grupo("oficina").build());
    }

    private SiemEventoDTO respaldo() {
        return exportacion("svc-respaldo", "10.20.10.9", "Campus", "SRV-BD", 5000, "5000 registros: respaldo programado").grupo("respaldo").build();
    }

    private SiemEventoDTO viaje() {
        return login("adm.portal", "198.51.100.77", "Colombia", true).detalle("MFA verificado").grupo("viaje").build();
    }

    private SiemEventoDTO baja() {
        return base(SiemEventoDTO.AUTENTICACION, SiemEventoDTO.ACCESO_DESHABILITADO, "SRV-BOLSA", "ex.alvarez", "192.0.2.61", "Ecuador", "Intento de acceso")
                .resultado(SiemEventoDTO.FALLIDO).detalle("Cuenta deshabilitada").grupo("baja").build();
    }

    private List<SiemEventoDTO> ruido(Random r) {
        List<SiemEventoDTO> l = new ArrayList<>();
        int n = 1 + r.nextInt(3);
        for (int k = 0; k < n; k++) {
            String u = NORMALES[r.nextInt(NORMALES.length)];
            double x = r.nextDouble();
            boolean campus = r.nextDouble() < 0.7;
            String ip = campus ? "10.20." + (30 + r.nextInt(20)) + "." + (10 + r.nextInt(200)) : "192.0.2." + (10 + r.nextInt(50));
            String lugar = campus ? "Campus" : "Ecuador";
            if (x < 0.4) {
                l.add(login(u, ip, lugar, r.nextDouble() >= 0.08).build());
            } else if (x < 0.7) {
                boolean empresa = "Empresa".equals(CUENTAS.get(u).rol());
                l.add(base(SiemEventoDTO.PORTAL, "CONSULTA", "SRV-BOLSA", u, ip, lugar, empresa ? "Revisión de postulaciones" : "Consulta de ofertas").build());
            } else {
                l.add(salida("PC-0" + (1 + r.nextInt(8)), "", "10.20.30." + (10 + r.nextInt(90)), DOMINIOS[r.nextInt(DOMINIOS.length)]).build());
            }
        }
        return l;
    }

    private SiemEventoDTOBuilder login(String cuenta, String ip, String ubicacion, boolean exito) {
        return base(SiemEventoDTO.AUTENTICACION, SiemEventoDTO.LOGIN, "SRV-BOLSA", cuenta, ip, ubicacion, "Inicio de sesión")
                .resultado(exito ? SiemEventoDTO.EXITOSO : SiemEventoDTO.FALLIDO);
    }

    private SiemEventoDTOBuilder exportacion(String cuenta, String ip, String ubicacion, String host, int cantidad, String detalle) {
        return base(SiemEventoDTO.PORTAL, SiemEventoDTO.EXPORTACION, host, cuenta, ip, ubicacion, "Exportación de registros")
                .cantidad(cantidad).detalle(detalle);
    }

    private SiemEventoDTOBuilder salida(String host, String cuenta, String ip, String dominio) {
        return base(SiemEventoDTO.FIREWALL, "CONEXION", host, cuenta, ip, null, "Conexión saliente")
                .detalle(dominio + ":443 permitida").dominio(dominio);
    }

    private SiemEventoDTOBuilder base(String fuente, String codigo, String host, String cuenta, String ip, String ubicacion, String accion) {
        Cuenta c = CUENTAS.get(cuenta);
        return SiemEventoDTO.builder().fuente(fuente).codigo(codigo).host(host).cuenta(cuenta).ip(ip).ubicacion(ubicacion).accion(accion)
                .rol(c != null ? c.rol() : null).privilegiada(c != null && c.privilegiada())
                .cuentaServicio(c != null && c.servicio()).deshabilitada(c != null && c.deshabilitada());
    }
}
