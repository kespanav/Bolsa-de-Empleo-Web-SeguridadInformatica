package com.example.demo.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** Evento normalizado del SIEM: mismo formato sin importar la fuente que lo generó. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiemEventoDTO {

    // Fuentes (seguridad.siem_fuente.codigo)
    public static final String AUTENTICACION = "AUTENTICACION";
    public static final String PORTAL = "PORTAL";
    public static final String BD = "BD";
    public static final String FIREWALL = "FIREWALL";
    public static final String CORREO = "CORREO";
    public static final String INTELIGENCIA = "INTELIGENCIA";

    // Códigos de evento que usan las reglas
    public static final String LOGIN = "LOGIN";
    public static final String ACCESO_DESHABILITADO = "ACCESO_DESHABILITADO";
    public static final String EXPORTACION = "EXPORTACION";
    public static final String CAMBIO_CREDENCIAL = "CAMBIO_CREDENCIAL";
    public static final String CAMBIO_ROL = "CAMBIO_ROL";
    public static final String BD_DELETE = "BD_DELETE";
    public static final String PATRON_ATAQUE = "PATRON_ATAQUE";
    public static final String ACCESO_DENEGADO = "ACCESO_DENEGADO";
    public static final String TOKEN_INVALIDO = "TOKEN_INVALIDO";

    public static final String EXITOSO = "Exitoso";
    public static final String FALLIDO = "Fallido";

    private Long idEvento;
    private LocalDateTime fechaHora;
    private String fuente;
    private String codigo;
    private String host;
    private String accion;
    private String resultado;
    private String detalle;
    private String cuenta;
    private String cuentaAfectada;
    private String rol;
    private String ip;
    private String ubicacion;
    private String dominio;
    private Integer cantidad;
    private boolean privilegiada;
    private boolean deshabilitada;
    private boolean cuentaServicio;
    private boolean datosPersonales;
    private boolean malicioso;
    private String grupo;
    private boolean procesado;
    private Long idUsuario;
    private Long idSesion;
    private Integer idAuditoria;
    private Long idTurno;
}
