package com.example.demo;

import com.example.demo.controller.PerfilController;
import com.example.demo.dto.ActualizarPerfilDTO;
import com.example.demo.service.IPerfilProfesionalService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Pruebas unitarias del MÓDULO de perfil profesional (nivel módulo).
 * Dos grandes pruebas:
 * 1) Registro de items del perfil con adjuntos (éxito, fallo de nube, sin archivo).
 * 2) Mantenimiento del perfil (eliminar item, datos personales, fecha inválida).
 */
@ExtendWith(MockitoExtension.class)
class ModuloPerfilProfesionalTest {

    @Mock
    private IPerfilProfesionalService iPerfilProfesionalService;

    @InjectMocks
    private PerfilController perfilController;

    private MockMultipartFile pdf(String nombre) {
        return new MockMultipartFile("archivo", nombre, "application/pdf", "Contenido binario simulado del certificado".getBytes());
    }

    /**
     * T-PER-01/02/03: Registro de items del perfil con adjuntos.
     */
    @Test
    void registroDeItemsDelPerfilConAdjuntos() throws Exception {
        // 1. Registro exitoso de curso con archivo adjunto
        MockMultipartFile archivoPdf = pdf("certificado_java.pdf");
        when(iPerfilProfesionalService.procesarYRegistrar(eq(10L), eq("curso"), any(), eq(archivoPdf)))
                .thenReturn(null); // Sin advertencia

        ResponseEntity<?> respuesta = perfilController.registrarCurso(10L, "Java Avanzado", "Udemy", 40, archivoPdf);
        assertEquals(HttpStatus.OK, respuesta.getStatusCode());
        verify(iPerfilProfesionalService, times(1)).procesarYRegistrar(eq(10L), eq("curso"), any(), eq(archivoPdf));

        // 2. Fallo de subida a la nube: guarda con advertencia
        when(iPerfilProfesionalService.procesarYRegistrar(eq(10L), eq("curso"), any(), eq(archivoPdf)))
                .thenReturn("No se pudo subir el archivo a la nube");

        ResponseEntity<?> respuestaConAdv = perfilController.registrarCurso(10L, "Java Avanzado", "Udemy", 40, archivoPdf);
        assertEquals(HttpStatus.OK, respuestaConAdv.getStatusCode());
        Map<?, ?> body = (Map<?, ?>) respuestaConAdv.getBody();
        assertNotNull(body);
        assertTrue(body.containsKey("advertencia"));

        // 3. Registro sin archivo: no procesa archivo nulo
        when(iPerfilProfesionalService.procesarYRegistrar(eq(10L), eq("curso"), any(), isNull()))
                .thenReturn(null);

        ResponseEntity<?> respuestaSinArchivo = perfilController.registrarCurso(10L, "Java Basico", "Platzi", 20, null);
        assertEquals(HttpStatus.OK, respuestaSinArchivo.getStatusCode());
        verify(iPerfilProfesionalService, times(1)).procesarYRegistrar(eq(10L), eq("curso"), any(), isNull());
    }

    /**
     * T-PER-04/05 + extra: Mantenimiento del perfil profesional.
     */
    @Test
    void mantenimientoDelPerfilProfesional() {
        // 1. Eliminar item delega al servicio
        ResponseEntity<?> respEliminar = perfilController.eliminarItemPerfil(10L, "curso", 5);
        assertEquals(HttpStatus.OK, respEliminar.getStatusCode());
        verify(iPerfilProfesionalService, times(1)).eliminarItem(10L, "curso", 5);

        // 2. Actualizar datos personales con fecha válida ISO 2000-05-10
        ActualizarPerfilDTO dtoValido = new ActualizarPerfilDTO();
        dtoValido.setNombreCompleto("Jeremy Jaramillo");
        dtoValido.setTelefono("0987654321");
        dtoValido.setFechaNacimiento("2000-05-10");
        dtoValido.setGenero("M");
        dtoValido.setIdCiudad(1);

        ResponseEntity<?> respUpdate = perfilController.actualizarDatosPersonales(10L, dtoValido);
        assertEquals(HttpStatus.OK, respUpdate.getStatusCode());
        verify(iPerfilProfesionalService, times(1)).actualizarDatosPersonales(
                eq(10L), eq("Jeremy"), eq("Jaramillo"), eq("2000-05-10"), eq("M"), eq("0987654321"), eq(1)
        );

        // 3. Fecha inválida (formato no ISO o futura) retorna error y nunca llama al servicio
        ActualizarPerfilDTO dtoFechaInvalida = new ActualizarPerfilDTO();
        dtoFechaInvalida.setNombreCompleto("Jeremy Jaramillo");
        dtoFechaInvalida.setFechaNacimiento("10/05/2000"); // Formato no parseable por ISO
        dtoFechaInvalida.setIdCiudad(1);

        ResponseEntity<?> respInvalida = perfilController.actualizarDatosPersonales(10L, dtoFechaInvalida);
        assertTrue(respInvalida.getStatusCode().isError());
        verify(iPerfilProfesionalService, times(1)).actualizarDatosPersonales(any(), any(), any(), any(), any(), any(), any()); // Sigue siendo 1
    }
}
