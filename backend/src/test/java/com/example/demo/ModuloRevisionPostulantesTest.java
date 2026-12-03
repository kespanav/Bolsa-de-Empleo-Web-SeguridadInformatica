package com.example.demo;

import com.example.demo.controller.RevisionPostulantesController;
import com.example.demo.dto.ItemEvaluacionDTO;
import com.example.demo.dto.PerfilPostulanteDTO;
import com.example.demo.dto.PostulanteResumenDTO;
import com.example.demo.dto.ResumenPerfilBaseDTO;
import com.example.demo.service.IPostulacionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Pruebas unitarias del MÓDULO de revisión de postulantes (nivel módulo).
 * Verifica la orquestación del controlador con el servicio de postulaciones.
 */
@ExtendWith(MockitoExtension.class)
class ModuloRevisionPostulantesTest {

    @Mock
    private IPostulacionService iPostulacionService;

    @InjectMocks
    private RevisionPostulantesController controller;

    /**
     * T-REV-01: Revisión completa de postulantes por oferta, detalle y evaluación.
     */
    @Test
    void revisionCompletaDePostulantes() {
        // 1. Listar candidatos de oferta retorna 200 OK
        PostulanteResumenDTO candidato = new PostulanteResumenDTO();
        candidato.setIdPostulacion(10L);
        candidato.setNombreCompleto("Jeremy Jaramillo");
        when(iPostulacionService.listarCandidatosPorOferta(5L)).thenReturn(List.of(candidato));

        ResponseEntity<List<PostulanteResumenDTO>> respLista = controller.obtenerCandidatosDeOferta(5L);
        assertEquals(HttpStatus.OK, respLista.getStatusCode());
        assertNotNull(respLista.getBody());
        assertEquals(1, respLista.getBody().size());

        // 2. Perfil inexistente retorna 404 NOT FOUND
        when(iPostulacionService.obtenerPerfilDelCandidato(999L)).thenReturn(null);
        ResponseEntity<PerfilPostulanteDTO> respNull = controller.verPerfilCompleto(999L);
        assertEquals(HttpStatus.NOT_FOUND, respNull.getStatusCode());

        // 3. Evaluar postulación general delega correctamente
        ItemEvaluacionDTO evalDto = new ItemEvaluacionDTO();
        evalDto.setEstado("Aprobada");
        evalDto.setObservacion("Cumple con todos los requisitos.");

        ResponseEntity<Void> respEval = controller.evaluarPostulacionGeneral(10L, evalDto);
        assertEquals(HttpStatus.OK, respEval.getStatusCode());
        verify(iPostulacionService, times(1)).evaluarPostulacionGeneral(eq(10L), eq("Aprobada"), eq("Cumple con todos los requisitos."));

        // 4. Error en servicio al evaluar responde 500 INTERNAL_SERVER_ERROR
        doThrow(new RuntimeException("DB Error")).when(iPostulacionService)
                .evaluarPostulacionGeneral(eq(11L), any(), any());
        ResponseEntity<Void> respError = controller.evaluarPostulacionGeneral(11L, evalDto);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, respError.getStatusCode());

        // 5. Perfil base null retorna 404 NOT FOUND
        when(iPostulacionService.obtenerPerfilBase(42L)).thenReturn(null);
        ResponseEntity<?> respBaseNull = controller.verPerfilBase(42L);
        assertEquals(HttpStatus.NOT_FOUND, respBaseNull.getStatusCode());
    }
}
