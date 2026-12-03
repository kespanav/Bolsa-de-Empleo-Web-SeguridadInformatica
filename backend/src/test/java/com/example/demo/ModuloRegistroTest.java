package com.example.demo;

import com.example.demo.controller.RegistroEmpresaController;
import com.example.demo.controller.RegistroPostulanteController;
import com.example.demo.model.Ciudad;
import com.example.demo.model.Usuario;
import com.example.demo.repository.CiudadRepository;
import com.example.demo.repository.UsuarioRepository;
import com.example.demo.service.AuthService;
import com.example.demo.service.IUsuarioService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Pruebas unitarias del MÓDULO de registro de candidato y empresa (nivel módulo).
 * 1) Flujo completo del registro de candidato (código, hash, ciudad, errores).
 * 2) Registro de empresa y manejo de duplicados.
 */
@ExtendWith(MockitoExtension.class)
class ModuloRegistroTest {

    @Mock
    private IUsuarioService usuarioService;

    @Mock
    private AuthService authService;

    @Mock
    private CiudadRepository ciudadRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @InjectMocks
    private RegistroPostulanteController registroPostulanteController;

    @InjectMocks
    private RegistroEmpresaController registroEmpresaController;

    private Map<String, Object> payloadCandidato;

    @BeforeEach
    void setUp() {
        payloadCandidato = new HashMap<>();
        payloadCandidato.put("Correo", "candidato@uteq.edu.ec");
        payloadCandidato.put("codigoIngresado", "123456");
        payloadCandidato.put("Nombre", "Jeremy");
        payloadCandidato.put("Apellido", "Jaramillo");
        payloadCandidato.put("Contrasena", "claveSegura123");
        payloadCandidato.put("Telefono", "0987654321");
        payloadCandidato.put("Genero", "M");
        payloadCandidato.put("FechaNacimiento", "2000-01-01");
        payloadCandidato.put("idCiudad", 1);
    }

    /**
     * T-REG-01/02/03/04: Flujo completo de registro de candidato.
     */
    @Test
    void flujoCompletoDelRegistroDeCandidato() {
        // 1. Registro exitoso con código válido (201 CREATED)
        when(authService.validarCodigo("candidato@uteq.edu.ec", "123456")).thenReturn(true);
        Ciudad ciudad = new Ciudad();
        ciudad.setIdCiudad(1);
        when(ciudadRepository.findById(1)).thenReturn(Optional.of(ciudad));

        ResponseEntity<?> respuesta = registroPostulanteController.registrarPostulante(payloadCandidato);
        assertEquals(HttpStatus.CREATED, respuesta.getStatusCode());

        // Verificar que la contraseña guardada tenga hash BCrypt ($2a$)
        ArgumentCaptor<Usuario> userCaptor = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioService, times(1)).registrarUsuarioNormal(userCaptor.capture());
        assertTrue(userCaptor.getValue().getContrasena().startsWith("$2a$") || userCaptor.getValue().getContrasena().startsWith("$2"));
        assertEquals("Jeremy", userCaptor.getValue().getNombre());
        verify(authService, times(1)).borrarCodigo("candidato@uteq.edu.ec");

        // 2. Código incorrecto (000000) retorna BAD_REQUEST 400
        payloadCandidato.put("codigoIngresado", "000000");
        when(authService.validarCodigo("candidato@uteq.edu.ec", "000000")).thenReturn(false);

        ResponseEntity<?> respMalo = registroPostulanteController.registrarPostulante(payloadCandidato);
        assertEquals(HttpStatus.BAD_REQUEST, respMalo.getStatusCode());

        // 3. Ciudad inexistente (99) retorna INTERNAL_SERVER_ERROR / BAD_REQUEST
        payloadCandidato.put("codigoIngresado", "123456");
        payloadCandidato.put("idCiudad", 99);
        when(ciudadRepository.findById(99)).thenReturn(Optional.empty());

        ResponseEntity<?> respCiudadInvalida = registroPostulanteController.registrarPostulante(payloadCandidato);
        assertTrue(respCiudadInvalida.getStatusCode().isError());
    }

    /**
     * T-REG-05/06: Registro de empresa y manejo de duplicados.
     */
    @Test
    void registroDeEmpresaYManejoDeDuplicados() {
        Map<String, Object> payloadEmpresa = new HashMap<>();
        payloadEmpresa.put("correo", "empresa@tech.ec");
        payloadEmpresa.put("nombreEmpresa", "Tech Solutions S.A.");
        payloadEmpresa.put("contrasena", "claveEmpresa123");
        payloadEmpresa.put("ruc", "0992345678001");
        payloadEmpresa.put("sitioWeb", "https://tech.ec");
        payloadEmpresa.put("descripcion", "Software & Cloud");
        payloadEmpresa.put("idCiudad", 1);

        Ciudad ciudad = new Ciudad();
        ciudad.setIdCiudad(1);
        when(ciudadRepository.findById(1)).thenReturn(Optional.of(ciudad));

        // Registro válido -> 201 CREATED
        ResponseEntity<?> respEmpresa = registroEmpresaController.registrarEmpresa(payloadEmpresa);
        assertEquals(HttpStatus.CREATED, respEmpresa.getStatusCode());
        verify(usuarioService, times(1)).registrarEmpresaCompleta(any(), eq("Tech Solutions S.A."), any(), any(), eq("0992345678001"));

        // Duplicado en base de datos (DataIntegrityViolationException) -> 400 Bad Request
        doThrow(new DataIntegrityViolationException("duplicate key value")).when(usuarioService)
                .registrarEmpresaCompleta(any(), any(), any(), any(), any());

        ResponseEntity<?> respDuplicado = registroEmpresaController.registrarEmpresa(payloadEmpresa);
        assertEquals(HttpStatus.BAD_REQUEST, respDuplicado.getStatusCode());
    }
}
