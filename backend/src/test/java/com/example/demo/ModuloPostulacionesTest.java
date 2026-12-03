package com.example.demo;

import com.example.demo.dto.ActualizarCursosDTO;
import com.example.demo.dto.PerfilProfesionalDTO;
import com.example.demo.repository.CursosRepository;
import com.example.demo.repository.Impl.PerfilProfesionalRepository;
import com.example.demo.repository.Impl.PostulacionCustomRepository;
import com.example.demo.repository.PostulacionRepository;
import com.example.demo.repository.UsuarioEmpresaRepository;
import com.example.demo.repository.UsuarioRepository;
import com.example.demo.repository.Views.IOfertaDatosIaDTO;
import com.example.demo.service.AzureStorageConfig;
import com.example.demo.service.EmailService;
import com.example.demo.service.GeminiAiService;
import com.example.demo.service.IPdfService;
import com.example.demo.service.Impl.CursosServicesImpl;
import com.example.demo.service.Impl.PdfServiceImpl;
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
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Pruebas unitarias del MÓDULO de postulaciones, documentos y cursos (backend, nivel módulo).
 * Cubre el flujo de postulación (validación de PDF y análisis con IA), la extracción
 * de texto de documentos y la actualización de cursos.
 */
@ExtendWith(MockitoExtension.class)
class ModuloPostulacionesTest {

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
    private CursosRepository cursosRepository;

    @InjectMocks
    private PostulacionServiceImpl postulacionService;

    private CursosServicesImpl cursosServices;
    private ObjectMapper objectMapper;

    private static final String TEXTO_CV_LARGO =
            "Curriculum vitae del candidato con experiencia en desarrollo de software, " +
            "manejo de Java, Spring Boot y bases de datos relacionales durante cinco años.";

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        cursosServices = new CursosServicesImpl(azureStorageConfig, cursosRepository);
    }

    private MockMultipartFile pdf(String nombre) {
        return new MockMultipartFile("archivo", nombre, "application/pdf", "dummy pdf content".getBytes());
    }

    /**
     * 1) Validación de PDF del CV y análisis de IA en postulación.
     */
    @Test
    void postulaYValidaElPdfDelCv() throws Exception {
        MockMultipartFile archivoPdf = pdf("mi_cv.pdf");

        // Caso A: PDF sin texto o vacío -> IllegalArgumentException y nunca registra
        when(iPdfService.extraerTextoDePdf(archivoPdf)).thenReturn("   ");
        assertThrows(IllegalArgumentException.class, () ->
                postulacionService.registrarPostulacion(1L, 10, archivoPdf));
        verify(postulacionRepository, never()).registrarPostulacionPro(any(), any(), any(), anyInt(), any());

        // Caso B: IA dictamina cv_valido = false -> IllegalArgumentException
        when(iPdfService.extraerTextoDePdf(archivoPdf)).thenReturn(TEXTO_CV_LARGO);
        IOfertaDatosIaDTO ofertaMock = mock(IOfertaDatosIaDTO.class);
        when(ofertaMock.getTitulo()).thenReturn("Desarrollador Java");
        when(ofertaMock.getDescripcion()).thenReturn("Experiencia en Backend");
        when(postulacionRepository.obtenerDatosOfertaParaIa(10)).thenReturn(ofertaMock);
        when(perfilProfesionalRepository.obtenerPerfilCompleto(1L)).thenReturn(new PerfilProfesionalDTO());

        ObjectNode respIaInvalida = objectMapper.createObjectNode();
        respIaInvalida.put("cv_valido", false);
        respIaInvalida.put("motivo_invalidez", "El archivo es una factura");
        when(geminiAiService.analizarCvConOferta(any(), any(), any(), any(), any())).thenReturn(respIaInvalida);

        assertThrows(IllegalArgumentException.class, () ->
                postulacionService.registrarPostulacion(1L, 10, archivoPdf));
        verify(azureStorageConfig, never()).subirDocumento(any());

        // Caso C: Postulación sin archivo (null) guarda directamente sin CV
        postulacionService.registrarPostulacion(1L, 10, null);
        verify(postulacionRepository, times(1)).registrarPostulacionPro(eq(1L), eq(10), isNull(), eq(0), isNull());
    }

    /**
     * 2) Procesa documentos y actualización de cursos.
     */
    @Test
    void procesaDocumentosYCursos() throws Exception {
        // A: PdfServiceImpl real ante archivo inválido o corrupto
        PdfServiceImpl pdfServiceImpl = new PdfServiceImpl();
        MockMultipartFile archivoBasura = new MockMultipartFile("archivo", "test.pdf", "application/pdf", "no-es-un-pdf-real".getBytes());
        String extraido = pdfServiceImpl.extraerTextoDePdf(archivoBasura);
        assertNull(extraido, "Un archivo binario corrupto debe retornar null en la extracción de texto");

        // B: Modificación de curso con certificado sube a Azure y actualiza
        MockMultipartFile certPdf = pdf("cert.pdf");
        when(azureStorageConfig.subirDocumento(certPdf)).thenReturn("https://storage.azure.com/cert.pdf");

        ActualizarCursosDTO dtoConCert = new ActualizarCursosDTO();
        dtoConCert.setIdCurso(5);
        dtoConCert.setNombreCurso("Spring Cloud");
        dtoConCert.setInstitucion("Udemy");
        dtoConCert.setHorasDuracion(40);
        dtoConCert.setArchivo(certPdf);

        cursosServices.modificarCursos(dtoConCert);
        verify(cursosRepository, times(1)).actualizarCurso(eq(5), eq("Spring Cloud"), eq("Udemy"), eq(40), eq("https://storage.azure.com/cert.pdf"));

        // C: Modificación de curso sin certificado actualiza con URL null
        ActualizarCursosDTO dtoSinCert = new ActualizarCursosDTO();
        dtoSinCert.setIdCurso(6);
        dtoSinCert.setNombreCurso("Docker");
        dtoSinCert.setInstitucion("Platzi");
        dtoSinCert.setHorasDuracion(20);
        dtoSinCert.setArchivo(null);

        cursosServices.modificarCursos(dtoSinCert);
        verify(cursosRepository, times(1)).actualizarCurso(eq(6), eq("Docker"), eq("Platzi"), eq(20), isNull());
    }

    /**
     * 3) Cancelación, consulta de CV y errores de base de datos en cursos.
     */
    @Test
    void cancelacionConsultaDelCvYErroresDeCurso() {
        // A: Cancelar postulación delega al repository
        postulacionService.cancelarPostulacion(33);
        verify(postulacionRepository, times(1)).cancelarPostulacionPro(33);

        // B: Obtener URL de CV con fallback
        when(postulacionRepository.obtenerUrlCvFn(44)).thenReturn(null);
        assertNull(postulacionService.obtenerUrlCV(44));

        when(postulacionRepository.obtenerUrlCvFn(45)).thenReturn("https://storage.azure.com/mi_cv.pdf");
        when(azureStorageConfig.resolverUrlAcceso("https://storage.azure.com/mi_cv.pdf"))
                .thenReturn("https://storage.azure.com/mi_cv.pdf?token=firmado");
        assertEquals("https://storage.azure.com/mi_cv.pdf?token=firmado", postulacionService.obtenerUrlCV(45));

        // C: Error en BD al modificar curso lanza RuntimeException
        doThrow(new RuntimeException("DB Connection lost")).when(cursosRepository).actualizarCurso(anyInt(), any(), any(), any(), any());
        ActualizarCursosDTO dtoError = new ActualizarCursosDTO();
        dtoError.setIdCurso(10);
        assertThrows(RuntimeException.class, () -> cursosServices.modificarCursos(dtoError));
    }
}
