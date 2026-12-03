package com.example.demo;

import com.example.demo.controller.GestionUserController;
import com.example.demo.dto.UsuarioTablaDTO;
import com.example.demo.model.Roles;
import com.example.demo.model.Usuario;
import com.example.demo.repository.UsuarioRepository;
import com.example.demo.service.IUsuarioService;
import com.example.demo.service.Impl.UsuarioServiceImpl;
import com.example.demo.service.NotificacionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Pruebas unitarias del MÓDULO de gestión de usuarios (admin).
 * Cubre listados, cambios de estado y reglas de protección al eliminar usuarios.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ModuloGestionUsuariosTest {

    @Mock
    private IUsuarioService usuarioServiceMock;

    @InjectMocks
    private GestionUserController gestionUserController;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private NotificacionService notificacionService;

    @InjectMocks
    private UsuarioServiceImpl usuarioServiceImpl;

    /**
     * T-USU-01/02/03: Listado y cambio de estado (con notificación de aprobación).
     */
    @Test
    void listadoYCambioDeEstadoDeUsuarios() {
        // 1. Listado general
        UsuarioTablaDTO userDto = mock(UsuarioTablaDTO.class);
        when(userDto.getId_usuario()).thenReturn(5L);
        when(userDto.getNombre()).thenReturn("Jeremy");

        when(usuarioServiceMock.obtenerUsuariosGenerales()).thenReturn(List.of(userDto));
        ResponseEntity<List<UsuarioTablaDTO>> respuestaListado = gestionUserController.obtenerTablaUsuarios();
        assertEquals(HttpStatus.OK, respuestaListado.getStatusCode());
        assertNotNull(respuestaListado.getBody());
        assertEquals(1, respuestaListado.getBody().size());

        // 2. Cambio de estado en Servicio real mockeado
        Usuario usuarioExistente = new Usuario();
        usuarioExistente.setIdUsuario(10L);
        usuarioExistente.setEstadoValidacion("Pendiente");

        when(usuarioRepository.findById(10L)).thenReturn(Optional.of(usuarioExistente));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));

        usuarioServiceImpl.cambiarEstadoUsuario(10L, "activo");

        assertEquals("activo", usuarioExistente.getEstadoValidacion());
        verify(usuarioRepository).save(usuarioExistente);
        verify(notificacionService, times(1)).crearYEnviarNotificacion(
                eq(10L), eq("empresa_aprobada"), any(), any(), any(), any()
        );

        // 3. Usuario inexistente lanza RuntimeException
        when(usuarioRepository.findById(99L)).thenReturn(Optional.empty());
        assertThrows(RuntimeException.class, () -> usuarioServiceImpl.cambiarEstadoUsuario(99L, "activo"));
    }

    /**
     * T-USU-04/05: Reglas protegidas de eliminación (admin, usuario con empresa asociada).
     */
    @Test
    void reglasProtegidasAlEliminarUnUsuario() {
        // Caso A: No se puede eliminar a un Administrador (idRol = 1)
        Usuario adminUser = new Usuario();
        adminUser.setIdUsuario(1L);
        Roles rolAdmin = new Roles();
        rolAdmin.setIdRol(1);
        adminUser.setRol(rolAdmin);

        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(adminUser));

        RuntimeException exAdmin = assertThrows(RuntimeException.class, () -> usuarioServiceImpl.eliminarUsuario(1L));
        assertTrue(exAdmin.getMessage().contains("Administrador"));
        verify(usuarioRepository, never()).delete(any());

        // Caso B: No se puede eliminar a un usuario con perfil de empresa vinculado
        Usuario empresaUser = new Usuario();
        empresaUser.setIdUsuario(2L);
        Roles rolEmpresa = new Roles();
        rolEmpresa.setIdRol(2);
        empresaUser.setRol(rolEmpresa);

        when(usuarioRepository.findById(2L)).thenReturn(Optional.of(empresaUser));
        when(jdbcTemplate.queryForObject(contains("empresas.usuario_empresa"), eq(Long.class), eq(2L))).thenReturn(1L);

        RuntimeException exEmpresa = assertThrows(RuntimeException.class, () -> usuarioServiceImpl.eliminarUsuario(2L));
        assertTrue(exEmpresa.getMessage().contains("perfil de empresa asociado"));
        verify(usuarioRepository, never()).delete(any());
    }
}
