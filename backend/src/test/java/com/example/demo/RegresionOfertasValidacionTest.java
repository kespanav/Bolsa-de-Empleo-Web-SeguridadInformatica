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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Pruebas de regresión del contrato OFERTAS ↔ VALIDACIÓN.
 * Verifica la integración de la publicación por empresa y la aprobación/rechazo del administrador.
 */
@ExtendWith(MockitoExtension.class)
class RegresionOfertasValidacionTest {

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

    private OfertaLaboralDTO dtoOferta;

    @BeforeEach
    void setUp() {
        dtoOferta = new OfertaLaboralDTO();
        dtoOferta.setIdEmpresa(10L);
        dtoOferta.setTitulo("Ingeniero de Software Senior");
        dtoOferta.setDescripcion("Desarrollo de microservicios con Spring Boot y despliegue en la nube.");
        dtoOferta.setIdCiudad(1);
        dtoOferta.setCantidadVacantes(2);
        dtoOferta.setExperienciaMinima(3);
        dtoOferta.setSalarioMin(new BigDecimal("1200.00"));
        dtoOferta.setSalarioMax(new BigDecimal("1800.00"));
        dtoOferta.setFechaCierre(LocalDate.now().plusMonths(2));
    }

    /**
     * 1) Flujo E2E de regresión: La empresa publica (Pendiente) y el administrador valida (Aprobado).
     */
    @Test
    void laEmpresaPublicaYElAdminValida() {
        when(usuarioEmpresaRepository.findById(10L)).thenReturn(Optional.empty());

        // 1. Empresa publica la oferta
        ofertaLaboralService.guardarOferta(dtoOferta);

        verify(ofertaRepository, times(1)).registrarOferta(
                eq(10L), any(), any(), any(), eq(1), eq("Ingeniero de Software Senior"),
                any(), eq(new BigDecimal("1200.00")), eq(new BigDecimal("1800.00")),
                eq(2), eq(3), any(), any(), any(), any()
        );

        // 2. Administrador aprueba la oferta
        OfertaLaboral ofertaExistente = new OfertaLaboral();
        ofertaExistente.setIdOferta(100);
        ofertaExistente.setFechaCierre(LocalDate.now().plusMonths(1));
        when(ofertaRepository.findById(100)).thenReturn(Optional.of(ofertaExistente));

        List<Object[]> listaDatos = new ArrayList<>();
        listaDatos.add(new Object[]{2L, "Ingeniero de Software Senior"});
        when(postulacionRepository.obtenerDatosEmpresaPorOfertaId(100)).thenReturn(listaDatos);

        ofertaLaboralService.cambiarEstadoOferta(100L, "aprobado");

        verify(ofertaRepository, times(1)).actualizarEstadoDirecto(100L, "aprobado");
        verify(notificacionService, times(1)).crearYEnviarNotificacion(
                eq(2L), eq("oferta_aprobada"), any(), any(), any(), any()
        );

        // 3. Oferta vencida no puede ser modificada
        ofertaExistente.setFechaCierre(LocalDate.now().minusDays(5));
        assertThrows(RuntimeException.class, () -> ofertaLaboralService.cambiarEstadoOferta(100L, "aprobado"));
    }

    /**
     * 2) Validaciones que bloquean la publicación y el flujo de notificación.
     */
    @Test
    void lasValidacionesBloquean() {
        // Variante A: Título en blanco
        dtoOferta.setTitulo("    ");
        assertThrows(IllegalArgumentException.class, () -> ofertaLaboralService.guardarOferta(dtoOferta));

        // Variante B: Salario invertido
        dtoOferta.setTitulo("Ingeniero de Software");
        dtoOferta.setSalarioMin(new BigDecimal("2000.00"));
        dtoOferta.setSalarioMax(new BigDecimal("1000.00"));
        assertThrows(IllegalArgumentException.class, () -> ofertaLaboralService.guardarOferta(dtoOferta));

        // Variante C: Fechas invertidas (fecha de cierre en el pasado)
        dtoOferta.setSalarioMin(new BigDecimal("1000.00"));
        dtoOferta.setSalarioMax(new BigDecimal("2000.00"));
        dtoOferta.setFechaCierre(LocalDate.now().minusDays(1));
        assertThrows(IllegalArgumentException.class, () -> ofertaLaboralService.guardarOferta(dtoOferta));

        // Variante D: Vacantes = 0
        dtoOferta.setFechaCierre(LocalDate.now().plusDays(10));
        dtoOferta.setCantidadVacantes(0);
        assertThrows(IllegalArgumentException.class, () -> ofertaLaboralService.guardarOferta(dtoOferta));

        // Verificar que ninguna oferta inválida haya llegado a persistirse
        verify(ofertaRepository, never()).save(any());
        verify(notificacionService, never()).notificarAdminsDirecto(any(), any(), any(), any(), any());
    }
}
