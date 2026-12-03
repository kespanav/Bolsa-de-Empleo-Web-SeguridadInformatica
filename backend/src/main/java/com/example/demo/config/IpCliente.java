package com.example.demo.config;

import jakarta.servlet.http.HttpServletRequest;

import java.util.regex.Pattern;

/** Obtiene la IP real del cliente y su ubicación lógica. */
public final class IpCliente {

    private static final Pattern PRIVADA = Pattern.compile(
            "^(127\\.|10\\.|192\\.168\\.|169\\.254\\.|172\\.(1[6-9]|2\\d|3[01])\\.|::1$|f[cd][0-9a-f]{2}:|fe80:).*",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern IPV4 = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}$");
    private static final Pattern IPV6 = Pattern.compile("^[0-9a-fA-F:]+$");

    private IpCliente() {
    }

    /**
     * Solo se confía en X-Forwarded-For cuando la conexión viene de un proxy interno, y se toma
     * el último salto (el que agregó ese proxy), porque los anteriores los puede inventar el cliente.
     */
    public static String obtener(HttpServletRequest request) {
        String remota = normalizar(request.getRemoteAddr());
        if (esPrivada(remota)) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                String[] saltos = xff.split(",");
                String candidata = normalizar(saltos[saltos.length - 1].trim());
                if (esValida(candidata)) return candidata;
            }
        }
        return remota;
    }

    public static String normalizar(String ip) {
        if (ip == null) return "";
        String v = ip.trim();
        if (v.equals("0:0:0:0:0:0:0:1") || v.equals("::1")) return "127.0.0.1";
        if (v.regionMatches(true, 0, "::ffff:", 0, 7)) v = v.substring(7);
        // 190.1.2.3:51234 -> 190.1.2.3
        if (v.indexOf(':') > 0 && v.indexOf(':') == v.lastIndexOf(':')) v = v.substring(0, v.indexOf(':'));
        return v;
    }

    public static boolean esValida(String ip) {
        if (ip == null || ip.isBlank() || ip.length() > 45) return false;
        if (IPV4.matcher(ip).matches()) {
            for (String p : ip.split("\\.")) if (Integer.parseInt(p) > 255) return false;
            return true;
        }
        return ip.contains(":") && IPV6.matcher(ip).matches();
    }

    public static boolean esPrivada(String ip) {
        return ip != null && PRIVADA.matcher(ip).matches();
    }

    public static boolean esLoopback(String ip) {
        return ip != null && (ip.startsWith("127.") || ip.equals("::1"));
    }

    public static String ubicacion(String ip) {
        if (ip == null || ip.isBlank()) return null;
        return esPrivada(ip) ? "Red local" : "Internet";
    }
}
