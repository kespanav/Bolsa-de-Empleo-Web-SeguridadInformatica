package com.example.demo;

import com.example.demo.controller.RevisionPostulantesController;
import com.example.demo.dto.ItemEvaluacionDTO;
import com.example.demo.dto.PerfilPostulanteDTO;
import com.example.demo.dto.PerfilProfesionalDTO;
import com.example.demo.dto.PostulanteResumenDTO;
import com.example.demo.repository.Impl.PerfilProfesionalRepository;
import com.example.demo.repository.Impl.PostulacionCustomRepository;
import com.example.demo.repository.PostulacionRepository;
import com.example.demo.repository.UsuarioEmpresaRepository;
import com.example.demo.repository.UsuarioRepository;
import com.example.demo.repository.Views.IMisPostulaciones;
import com.example.demo.repository.Views.IOfertaDatosIaDTO;
import com.example.demo.service.AzureStorageConfig;
import com.example.demo.service.EmailService;
import com.example.demo.service.GeminiAiService;
import com.example.demo.service.IPdfService;
import com.example.demo.service.IPostulacionService;
import com.example.demo.service.Impl.PostulacionServiceImpl;
import com.example.demo.service.NotificacionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Pruebas de regresión del contrato POSTULACIÓN ↔ REVISIÓN.
 * Conecta el flujo del candidato al subir su CV y el del reclutador al evaluar.
 */
@ExtendWith(MockitoExtension.class)
class RegresionPostulacionRevisionTest {

    @Mock
    private PostulacionRepository postulacionRepository;

    @Mock
    private AzureStorageConfig azureStorageConfig;

    @Mock
    private PostulacionCustomRepository postulacionCustomRepository;

    @Mock
    private NotificacionService notificacionService;

    @Mock
    private IPdfService iPdfService;

    @Mock
    private GeminiAiService geminiAiService;

    @Mock
    private PerfilProfesionalRepository perfilProfesionalRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private UsuarioEmpresaRepository usuarioEmpresaRepository;

    @Mock
    private EmailService emailService;

    @Mock
    private IPostulacionService iPostulacionServiceMock;

    @InjectMocks
    private PostulacionServiceImpl postulacionService;

    @InjectMocks
    private RevisionPostulantesController revisionController;

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
    }

    /**
     * 1) Flujo desde el CV del candidato hasta la evaluación de la empresa.
     */
    @Test
    void delCvDelCandidatoALaEvaluacion() throws Exception {
        MockMultipartFile pdfCv = new MockMultipartFile("archivo", "curriculum.pdf", "application/pdf", "Contenido del CV".getBytes());

        when(iPdfService.extraerTextoDePdf(pdfCv)).thenReturn(
                "Ingeniero en software graduado de la UTEQ con experiencia en Angular, Java y Spring Boot."
        );

        IOfertaDatosIaDTO ofertaIa = mock(IOfertaDatosIaDTO.class);
        when(ofertaIa.getTitulo()).thenReturn("Desarrollador Fullstack");
        when(postulacionRepository.obtenerDatosOfertaParaIa(5)).thenReturn(ofertaIa);
        when(perfilProfesionalRepository.obtenerPerfilCompleto(10L)).thenReturn(new PerfilProfesionalDTO());

        ObjectNode respIaValida = objectMapper.createObjectNode();
        respIaValida.put("cv_valido", true);
        ObjectNode matchNode = respIaValida.putObject("match_oferta");
        matchNode.put("porcentaje", 85);
        when(geminiAiService.analizarCvConOferta(any(), any(), any(), any(), any())).thenReturn(respIaValida);

        when(azureStorageConfig.subirDocumento(pdfCv)).thenReturn("https://storage.azure.com/curriculum.pdf");

        // 1. Candidato postula
        postulacionService.registrarPostulacion(10L, 5, pdfCv);

        verify(postulacionRepository, times(1)).registrarPostulacionPro(
                eq(10L), eq(5), eq("https://storage.azure.com/curriculum.pdf"), eq(85), any()
        );

        // 2. Reclutador evalúa y acepta postulación
        ItemEvaluacionDTO eval = new ItemEvaluacionDTO();
        eval.setEstado("Aceptada");
        eval.setObservacion("Candidato altamente calificado.");

        ResponseEntity<Void> respEval = revisionController.evaluarPostulacionGeneral(77L, eval);
        assertEquals(HttpStatus.OK, respEval.getStatusCode());
        verify(iPostulacionServiceMock, times(1)).evaluarPostulacionGeneral(eq(77L), eq("Aceptada"), eq("Candidato altamente calificado."));
    }

    /**
     * 2) La revisión consulta lo que la postulación registró.
     */
    @Test
    void laRevisionConsultaLoQueLaPostulacionRegistro() {
        // Listar candidatos de la oferta 10L
        PostulanteResumenDTO resumen = new PostulanteResumenDTO();
        resumen.setIdPostulacion(77L);
        resumen.setNombreCompleto("Jeremy Jaramillo");
        when(iPostulacionServiceMock.listarCandidatosPorOferta(10L)).thenReturn(List.of(resumen));

        ResponseEntity<List<PostulanteResumenDTO>> respLista = revisionController.obtenerCandidatosDeOferta(10L);
        assertEquals(HttpStatus.OK, respLista.getStatusCode());
        assertEquals(1, respLista.getBody().size());

        // Ver perfil con URL de CV
        PerfilPostulanteDTO perfil = new PerfilPostulanteDTO();
        perfil.setIdUsuario(10L);
        perfil.setArchivoCv("https://storage.azure.com/curriculum.pdf");
        when(iPostulacionServiceMock.obtenerPerfilDelCandidato(77L)).thenReturn(perfil);

        ResponseEntity<PerfilPostulanteDTO> respPerfil = revisionController.verPerfilCompleto(77L);
        assertEquals(HttpStatus.OK, respPerfil.getStatusCode());
        assertEquals("https://storage.azure.com/curriculum.pdf", respPerfil.getBody().getArchivoCv());

        // Perfil 999 no existe -> 404
        when(iPostulacionServiceMock.obtenerPerfilDelCandidato(999L)).thenReturn(null);
        assertEquals(HttpStatus.NOT_FOUND, revisionController.verPerfilCompleto(999L).getStatusCode());

        // Listar mis postulaciones delega
        when(iPostulacionServiceMock.listarMisPostulaciones(10L)).thenReturn(List.of(mock(IMisPostulaciones.class)));
        ResponseEntity<?> respMisPostulaciones = revisionController.listarMisPostulaciones(10L);
        assertEquals(HttpStatus.OK, respMisPostulaciones.getStatusCode());
    }
}
