package com.example.demo;

import com.example.demo.controller.AdminController;
import com.example.demo.model.Usuario;
import com.example.demo.repository.CiudadRepository;
import com.example.demo.repository.UsuarioEmpresaRepository;
import com.example.demo.repository.UsuarioRepository;
import com.example.demo.service.EmailService;
import com.example.demo.service.IUsuarioService;
import com.example.demo.service.Impl.UsuarioServiceImpl;
import com.example.demo.service.NotificacionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Pruebas unitarias del MÓDULO de validación de empresas (admin).
 * 1) Nivel servicio: aprobar notifica, rechazar no notifica, inexistente falla.
 * 2) Nivel controlador: rechazo avisa por correo al dueño, la aprobación no envía correo, y un error del servicio responde 404.
 */
@ExtendWith(MockitoExtension.class)
class ModuloValidacionEmpresasTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private IUsuarioService usuarioServiceMock;

    @Mock
    private UsuarioEmpresaRepository usuarioEmpresaRepository;

    @Mock
    private CiudadRepository ciudadRepository;

    @Mock
    private EmailService emailService;

    @Mock
    private NotificacionService notificacionService;

    @InjectMocks
    private AdminController adminController;

    @InjectMocks
    private UsuarioServiceImpl usuarioServiceImpl;

    /**
     * T-VEM-01/02: Validación de empresas en el servicio (aprobación y rechazo).
     */
    @Test
    void validacionDeEmpresasEnElServicio() {
        Usuario empresaUser = new Usuario();
        empresaUser.setIdUsuario(10L);
        empresaUser.setEstadoValidacion("Pendiente");

        when(usuarioRepository.findById(10L)).thenReturn(Optional.of(empresaUser));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));

        // 1. Aprobar empresa cambia estado a 'aprobado' y envía notificación in-app
        usuarioServiceImpl.cambiarEstadoUsuario(10L, "aprobado");
        assertEquals("aprobado", empresaUser.getEstadoValidacion());
        verify(notificacionService, times(1)).crearYEnviarNotificacion(
                eq(10L), eq("empresa_aprobada"), any(), any(), any(), any()
        );

        // 2. Rechazar empresa cambia estado sin emitir notificación de aprobación
        reset(notificacionService);
        usuarioServiceImpl.cambiarEstadoUsuario(10L, "Rechazado");
        assertEquals("Rechazado", empresaUser.getEstadoValidacion());
        verify(notificacionService, never()).crearYEnviarNotificacion(any(), any(), any(), any(), any(), any());

        // 3. Usuario inexistente lanza RuntimeException
        when(usuarioRepository.findById(99L)).thenReturn(Optional.empty());
        assertThrows(RuntimeException.class, () -> usuarioServiceImpl.cambiarEstadoUsuario(99L, "aprobado"));
    }

    /**
     * T-VEM-03: Validación de empresas en el controlador y envío de correos.
     */
    @Test
    void validacionDeEmpresasEnElControlador() {
        Usuario empresaUser = new Usuario();
        empresaUser.setIdUsuario(20L);
        empresaUser.setNombre("Tech Innovators");
        empresaUser.setCorreo("contacto@techinnovators.ec");

        when(usuarioRepository.findById(20L)).thenReturn(Optional.of(empresaUser));

        // 1. Rechazo de empresa envía correo al dueño
        ResponseEntity<?> respRechazo = adminController.cambiarEstadoEmpresa(20L, Map.of("nuevoEstado", "Rechazado"));
        assertEquals(HttpStatus.OK, respRechazo.getStatusCode());
        verify(emailService, times(1)).enviarCorreoValidacion(eq("contacto@techinnovators.ec"), eq("Tech Innovators"), eq("Rechazado"));

        // 2. Aprobación de empresa no envía correo de rechazo
        reset(emailService);
        ResponseEntity<?> respAprobado = adminController.cambiarEstadoEmpresa(20L, Map.of("nuevoEstado", "Aprobado"));
        assertEquals(HttpStatus.OK, respAprobado.getStatusCode());
        verify(emailService, never()).enviarCorreoValidacion(any(), any(), any());

        // 3. Error en el servicio (Usuario no encontrado) responde 404
        doThrow(new RuntimeException("Usuario no encontrado")).when(usuarioServiceMock).cambiarEstadoUsuario(eq(404L), any());
        ResponseEntity<?> respError = adminController.cambiarEstadoEmpresa(404L, Map.of("nuevoEstado", "Aprobado"));
        assertEquals(HttpStatus.NOT_FOUND, respError.getStatusCode());
    }
}
