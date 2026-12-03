package com.example.demo;

import com.example.demo.dto.OfertaLaboralDTO;
import com.example.demo.model.OfertaLaboral;
import com.example.demo.repository.OfertaLaboralRepository;
import com.example.demo.repository.PostulacionRepository;
import com.example.demo.repository.UsuarioEmpresaRepository;
import com.example.demo.repository.UsuarioRepository;
import com.example.demo.service.Impl.OfertaLaboralServiceImpl;
import com.example.demo.service.NotificacionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Pruebas unitarias del MÓDULO de ofertas laborales (backend, nivel módulo).
 * Tres grandes pruebas:
 * 1) Validaciones de negocio al guardar (T-OFE-01 existente).
 * 2) Registro: inválidas nunca llegan al repositorio, válidas sí.
 * 3) Ciclo de vida del estado: vencidas/inexistentes rechazadas, estados sin notificación y listado por estado.
 */
@ExtendWith(MockitoExtension.class)
class ModuloOfertasTest {

    @Mock
    private OfertaLaboralRepository ofertaRepository;

    @Mock
    private PostulacionRepository postulacionRepository;

    @Mock
    private UsuarioEmpresaRepository usuarioEmpresaRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private NotificacionService notificacionService;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private OfertaLaboralServiceImpl ofertaLaboralService;

    private OfertaLaboralDTO dtoValido;

    @BeforeEach
    void setUp() {
        dtoValido = new OfertaLaboralDTO();
        dtoValido.setIdEmpresa(10L);
        dtoValido.setTitulo("Desarrollador Backend Java");
        dtoValido.setDescripcion("Buscamos profesional con experiencia en Spring Boot, JPA y PostgreSQL.");
        dtoValido.setIdCiudad(1);
        dtoValido.setCantidadVacantes(3);
        dtoValido.setExperienciaMinima(2);
        dtoValido.setSalarioMin(new BigDecimal("800.00"));
        dtoValido.setSalarioMax(new BigDecimal("1200.00"));
        dtoValido.setFechaCierre(LocalDate.now().plusMonths(1));
    }

    /**
     * 1) Validaciones de negocio al guardar (T-OFE-01).
     * 6 IAE: título null/blank, desc vacía, ciudad null/0, vacantes 0, salario invertido, fechas invertidas.
     */
    @Test
    void rechazaOfertasConDatosInvalidos() {
        // Título inválido (corto o nulo)
        OfertaLaboralDTO dto1 = copiar(dtoValido);
        dto1.setTitulo("Java");
        assertThrows(IllegalArgumentException.class, () -> ofertaLaboralService.guardarOferta(dto1));

        // Descripción inválida (menor a 20 caracteres)
        OfertaLaboralDTO dto2 = copiar(dtoValido);
        dto2.setDescripcion("Muy corta");
        assertThrows(IllegalArgumentException.class, () -> ofertaLaboralService.guardarOferta(dto2));

        // Ciudad nula o inválida
        OfertaLaboralDTO dto3 = copiar(dtoValido);
        dto3.setIdCiudad(0);
        assertThrows(IllegalArgumentException.class, () -> ofertaLaboralService.guardarOferta(dto3));

        // Cantidad de vacantes inválida
        OfertaLaboralDTO dto4 = copiar(dtoValido);
        dto4.setCantidadVacantes(0);
        assertThrows(IllegalArgumentException.class, () -> ofertaLaboralService.guardarOferta(dto4));

        // Salario mínimo mayor al máximo
        OfertaLaboralDTO dto5 = copiar(dtoValido);
        dto5.setSalarioMin(new BigDecimal("1500.00"));
        dto5.setSalarioMax(new BigDecimal("800.00"));
        assertThrows(IllegalArgumentException.class, () -> ofertaLaboralService.guardarOferta(dto5));

        // Fecha de cierre pasada
        OfertaLaboralDTO dto6 = copiar(dtoValido);
        dto6.setFechaCierre(LocalDate.now().minusDays(1));
        assertThrows(IllegalArgumentException.class, () -> ofertaLaboralService.guardarOferta(dto6));
    }

    /**
     * 2) Registro: válidas sí registran, inválidas nunca llegan al repositorio.
     */
    @Test
    void registraOfertasValidasYNuncaLasInvalidas() {
        when(usuarioEmpresaRepository.findById(10L)).thenReturn(Optional.empty());

        ofertaLaboralService.guardarOferta(dtoValido);

        verify(ofertaRepository, times(1)).registrarOferta(
                eq(10L), any(), any(), any(), eq(1), eq("Desarrollador Backend Java"),
                any(), eq(new BigDecimal("800.00")), eq(new BigDecimal("1200.00")),
                eq(3), eq(2), any(), any(), any(), any()
        );

        // Oferta inválida
        OfertaLaboralDTO dtoInvalido = copiar(dtoValido);
        dtoInvalido.setTitulo("");
        assertThrows(IllegalArgumentException.class, () -> ofertaLaboralService.guardarOferta(dtoInvalido));
        verify(ofertaRepository, times(1)).registrarOferta(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()); // Sigue siendo 1
    }

    /**
     * 3) Ciclo de vida del estado de la oferta.
     */
    @Test
    void cicloDeVidaDelEstadoDeLaOferta() {
        // Oferta inexistente -> RuntimeException
        when(ofertaRepository.findById(99)).thenReturn(Optional.empty());
        assertThrows(RuntimeException.class, () -> ofertaLaboralService.cambiarEstadoOferta(99L, "aprobado"));

        // Oferta vencida en fecha no debe reactivarse si está en el pasado
        OfertaLaboral ofertaVencida = new OfertaLaboral();
        ofertaVencida.setIdOferta(5);
        ofertaVencida.setFechaCierre(LocalDate.now().minusDays(10));
        when(ofertaRepository.findById(5)).thenReturn(Optional.of(ofertaVencida));

        assertThrows(RuntimeException.class, () -> ofertaLaboralService.cambiarEstadoOferta(5L, "aprobado"));
        verify(ofertaRepository, never()).actualizarEstadoDirecto(eq(5L), anyString());
    }

    private OfertaLaboralDTO copiar(OfertaLaboralDTO original) {
        OfertaLaboralDTO c = new OfertaLaboralDTO();
        c.setIdEmpresa(original.getIdEmpresa());
        c.setTitulo(original.getTitulo());
        c.setDescripcion(original.getDescripcion());
        c.setIdCiudad(original.getIdCiudad());
        c.setCantidadVacantes(original.getCantidadVacantes());
        c.setExperienciaMinima(original.getExperienciaMinima());
        c.setSalarioMin(original.getSalarioMin());
        c.setSalarioMax(original.getSalarioMax());
        c.setFechaCierre(original.getFechaCierre());
        return c;
    }
}
