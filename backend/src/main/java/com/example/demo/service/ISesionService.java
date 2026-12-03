package com.example.demo.service;

public interface ISesionService {
    Long registrarLogin(Integer idSeguridad, String navegador, String dispositivo);

    /** Con la IP real del cliente (inet_client_addr() solo ve la IP del servidor de aplicación). */
    Long registrarLogin(Integer idSeguridad, String navegador, String dispositivo, String ip);

    /** Cierra la sesión indicada en el token cuando la sesión HTTP ya no existe. */
    void registrarLogoutPorSesion(Long idSesion);

    void registrarLogout(Integer idSeguridad);
    void actualizarEstadoCuentaYSesion(Long idSesion, String estadoCuenta);

    void normalizarSesionesActivasDuplicadas();
}