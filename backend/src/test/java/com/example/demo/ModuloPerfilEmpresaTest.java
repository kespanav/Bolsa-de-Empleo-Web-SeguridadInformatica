package com.example.demo;

import com.example.demo.dto.UsuarioEmpresaDTO;
import com.example.demo.model.Usuario;
import com.example.demo.model.UsuarioEmpresa;
import com.example.demo.repository.UsuarioEmpresaRepository;
import com.example.demo.repository.UsuarioRepository;
import com.example.demo.service.Impl.UsuarioEmpresaServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Pruebas unitarias del MÓDULO de perfil empresa (backend, nivel módulo).
 */
@ExtendWith(MockitoExtension.class)
class ModuloPerfilEmpresaTest {

    @Mock
    private UsuarioEmpresaRepository empresaRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @InjectMocks
    private UsuarioEmpresaServiceImpl usuarioEmpresaService;

    /**
     * T-EMP-01: Edición y consulta del perfil de empresa.
     */
    @Test
    void perfilDeLaEmpresaEdicionYConsulta() {
        // 1. Edición de perfil de empresa
        UsuarioEmpresaDTO editDto = new UsuarioEmpresaDTO();
        editDto.setNombre("Tech Solutions S.A.");
        editDto.setSitioWeb("https://techsolutions.ec");
        editDto.setDescripcion("Innovación tecnológica y software.");

        UsuarioEmpresaDTO resultadoEdit = usuarioEmpresaService.editar(5L, editDto);

        assertNotNull(resultadoEdit);
        assertEquals(5L, resultadoEdit.getIdEmpresa());
        assertEquals("Tech Solutions S.A.", resultadoEdit.getNombre());
        verify(empresaRepository, times(1)).actualizarDatosEmpresa(
                eq(5), eq("Tech Solutions S.A."), eq("https://techsolutions.ec"), eq("Innovación tecnológica y software.")
        );

        // 2. Consulta de perfil por ID de usuario
        Usuario usuario = new Usuario();
        usuario.setIdUsuario(10L);
        usuario.setNombre("Tech Solutions");
        usuario.setCorreo("contacto@techsolutions.ec");

        UsuarioEmpresa empresa = new UsuarioEmpresa();
        empresa.setIdEmpresa(5L);
        empresa.setUsuario(usuario);
        empresa.setRuc("0992345678001");
        empresa.setSitioWeb("https://techsolutions.ec");
        empresa.setDescripcion("Desarrollo de software.");

        when(empresaRepository.findByUsuario_IdUsuario(10L)).thenReturn(Optional.of(empresa));
        when(empresaRepository.obtenerUrlImagenPorUsuario(10L)).thenReturn("https://res.cloudinary.com/demo/logo.png");

        UsuarioEmpresaDTO dtoObtenido = usuarioEmpresaService.ObtenerIdUsuario(10L);

        assertNotNull(dtoObtenido);
        assertEquals(5L, dtoObtenido.getIdEmpresa());
        assertEquals(10L, dtoObtenido.getIdUsuario());
        assertEquals("0992345678001", dtoObtenido.getRuc());
        assertEquals("https://res.cloudinary.com/demo/logo.png", dtoObtenido.getUrlImagen());

        // 3. Consulta de usuario sin empresa lanza RuntimeException
        when(empresaRepository.findByUsuario_IdUsuario(42L)).thenReturn(Optional.empty());
        RuntimeException ex = assertThrows(RuntimeException.class, () -> usuarioEmpresaService.ObtenerIdUsuario(42L));
        assertTrue(ex.getMessage().contains("Empresa no encontrada"));
    }
}
