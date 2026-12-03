package com.example.demo;

import com.example.demo.controller.RegistroPostulanteController;
import com.example.demo.model.Ciudad;
import com.example.demo.repository.CiudadRepository;
import com.example.demo.repository.UsuarioRepository;
import com.example.demo.service.AuthService;
import com.example.demo.service.IUsuarioService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Pruebas de regresión del contrato REGISTRO ↔ AUTENTICACIÓN.
 * Valida la integridad en el ciclo de vida del código temporal de verificación.
 */
@ExtendWith(MockitoExtension.class)
class RegresionRegistroAutenticacionTest {

    @Mock
    private IUsuarioService usuarioService;

    @Mock
    private AuthService authService;

    @Mock
    private CiudadRepository ciudadRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @InjectMocks
    private RegistroPostulanteController registroController;

    private Map<String, Object> payload;

    @BeforeEach
    void setUp() {
        payload = new HashMap<>();
        payload.put("Correo", "verificacion@uteq.edu.ec");
        payload.put("Nombre", "Estudiante");
        payload.put("Apellido", "Graduado");
        payload.put("Contrasena", "claveSegura123");
        payload.put("Telefono", "0987654321");
        payload.put("Genero", "M");
        payload.put("FechaNacimiento", "2000-01-01");
        payload.put("idCiudad", 1);
    }

    /**
     * 1) Código emitido por autenticación permite registro y queda invalidado tras su uso.
     */
    @Test
    void elCodigoEmitidoPorAutenticacion() {
        Ciudad ciudad = new Ciudad();
        ciudad.setIdCiudad(1);
        when(ciudadRepository.findById(1)).thenReturn(Optional.of(ciudad));

        // AuthService emite el código 123456
        when(authService.validarCodigo("verificacion@uteq.edu.ec", "123456")).thenReturn(true).thenReturn(false);
        payload.put("codigoIngresado", "123456");

        // 1. Registro exitoso
        ResponseEntity<?> resp = registroController.registrarPostulante(payload);
        assertEquals(HttpStatus.CREATED, resp.getStatusCode());
        verify(usuarioService, times(1)).registrarUsuarioNormal(any());
        verify(authService, times(1)).borrarCodigo("verificacion@uteq.edu.ec");

        // 2. Reúso del mismo código debe ser rechazado (400 Bad Request)
        ResponseEntity<?> respReuso = registroController.registrarPostulante(payload);
        assertEquals(HttpStatus.BAD_REQUEST, respReuso.getStatusCode());
    }

    /**
     * 2) Códigos incorrectos, reintentos válidos y expiración temporal.
     */
    @Test
    void codigosIncorrectosYExpirados() throws Exception {
        Ciudad ciudad = new Ciudad();
        ciudad.setIdCiudad(1);
        lenient().when(ciudadRepository.findById(1)).thenReturn(Optional.of(ciudad));

        // 1. Código erróneo 999999 falla con 400 y nunca registra
        when(authService.validarCodigo("verificacion@uteq.edu.ec", "999999")).thenReturn(false);
        payload.put("codigoIngresado", "999999");
        ResponseEntity<?> respMalo = registroController.registrarPostulante(payload);
        assertEquals(HttpStatus.BAD_REQUEST, respMalo.getStatusCode());
        verify(usuarioService, never()).registrarUsuarioNormal(any());

        // 2. Reintento con código correcto 123456 tiene éxito
        when(authService.validarCodigo("verificacion@uteq.edu.ec", "123456")).thenReturn(true);
        payload.put("codigoIngresado", "123456");
        ResponseEntity<?> respBueno = registroController.registrarPostulante(payload);
        assertEquals(HttpStatus.CREATED, respBueno.getStatusCode());
        verify(usuarioService, times(1)).registrarUsuarioNormal(any());

        // 3. Código expirado (> 5 minutos)
        when(authService.validarCodigo("expirado@uteq.edu.ec", "654321")).thenReturn(false);
        payload.put("Correo", "expirado@uteq.edu.ec");
        payload.put("codigoIngresado", "654321");

        ResponseEntity<?> respExpirado = registroController.registrarPostulante(payload);
        assertEquals(HttpStatus.BAD_REQUEST, respExpirado.getStatusCode());
    }
}
