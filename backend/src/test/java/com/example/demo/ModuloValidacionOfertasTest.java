package com.example.demo;

import com.example.demo.model.OfertaLaboral;
import com.example.demo.repository.OfertaLaboralRepository;
import com.example.demo.repository.PostulacionRepository;
import com.example.demo.service.Impl.OfertaLaboralServiceImpl;
import com.example.demo.service.NotificacionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Pruebas unitarias del MÓDULO de validación de ofertas (admin).
 * Prueba la aprobación, rechazo y resiliencia ante fallos en el servicio de notificaciones.
 */
@ExtendWith(MockitoExtension.class)
class ModuloValidacionOfertasTest {

    @Mock
    private OfertaLaboralRepository ofertaRepository;

    @Mock
    private PostulacionRepository postulacionRepository;

    @Mock
    private NotificacionService notificacionService;

    @InjectMocks
    private OfertaLaboralServiceImpl ofertaLaboralService;

    private OfertaLaboral ofertaActiva;

    @BeforeEach
    void setUp() {
        ofertaActiva = new OfertaLaboral();
        ofertaActiva.setIdOferta(15);
        ofertaActiva.setTitulo("Desarrollador Java Spring");
        ofertaActiva.setFechaCierre(LocalDate.now().plusMonths(1));
    }

    /**
     * T-VOF-01: Aprobación, rechazo y resiliencia ante fallos en el envío de correos/notificaciones.
     */
    @Test
    void aprobacionRechazoYResilienciaDeNotificaciones() {
        when(ofertaRepository.findById(15)).thenReturn(Optional.of(ofertaActiva));

        List<Object[]> datosEmpresa = new ArrayList<>();
        datosEmpresa.add(new Object[]{100L, "Desarrollador Java Spring"});
        when(postulacionRepository.obtenerDatosEmpresaPorOfertaId(15)).thenReturn(datosEmpresa);

        // 1. Aprobación exitosa envía notificación a la empresa
        ofertaLaboralService.cambiarEstadoOferta(15L, "aprobado");
        verify(ofertaRepository, times(1)).actualizarEstadoDirecto(eq(15L), eq("aprobado"));
        verify(notificacionService, times(1)).crearYEnviarNotificacion(
                eq(100L), eq("oferta_aprobada"), any(), any(), any(), any()
        );

        // 2. Resiliencia: Si el servicio de notificación falla (ej. correo caído), no revierte el cambio de estado
        doThrow(new RuntimeException("Servicio de correo temporalmente inaccesible"))
                .when(notificacionService).crearYEnviarNotificacion(any(), any(), any(), any(), any(), any());

        assertDoesNotThrow(() -> ofertaLaboralService.cambiarEstadoOferta(15L, "aprobado"),
                "El fallo en notificaciones no debe abortar la aprobación de la oferta");
        verify(ofertaRepository, times(2)).actualizarEstadoDirecto(eq(15L), eq("aprobado"));

        // 3. Rechazo de oferta actualiza estado y nunca envía notificación de aprobación
        reset(notificacionService);
        ofertaLaboralService.cambiarEstadoOferta(15L, "rechazado");
        verify(ofertaRepository, times(1)).actualizarEstadoDirecto(eq(15L), eq("rechazado"));
        verify(notificacionService, never()).crearYEnviarNotificacion(any(), any(), any(), any(), any(), any());
    }
}
