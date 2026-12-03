package com.example.demo;

import com.example.demo.dto.JSearchResponseDTO;
import com.example.demo.service.JSearchRapidApiService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Pruebas unitarias del MÓDULO de búsqueda de empleo (JSearch/RapidAPI).
 * El cliente HTTP se mockea para evitar llamadas reales a internet.
 */
@ExtendWith(MockitoExtension.class)
class ModuloBusquedaEmpleoTest {

    private JSearchRapidApiService jSearchRapidApiService;
    private ObjectMapper objectMapper;

    @Mock
    private HttpClient httpClientMock;

    @Mock
    private HttpResponse<String> httpResponseMock;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        jSearchRapidApiService = new JSearchRapidApiService(objectMapper);
        ReflectionTestUtils.setField(jSearchRapidApiService, "baseUrl", "https://jsearch.p.rapidapi.com");
        ReflectionTestUtils.setField(jSearchRapidApiService, "rapidApiHost", "jsearch.p.rapidapi.com");
        ReflectionTestUtils.setField(jSearchRapidApiService, "rapidApiKey", "clave-prueba-rapidapi-12345");
        ReflectionTestUtils.setField(jSearchRapidApiService, "httpClient", httpClientMock);
    }

    /**
     * 1) Validaciones de entrada y configuración.
     */
    @Test
    void validaLaEntradaYLaConfiguracionAntesDeConsultar() {
        // Query vacío o nulo -> IllegalArgumentException
        assertThrows(IllegalArgumentException.class, () ->
                jSearchRapidApiService.buscarOfertas(null, 1, "ec", "all", "es", false));
        assertThrows(IllegalArgumentException.class, () ->
                jSearchRapidApiService.buscarOfertas("   ", 1, "ec", "all", "es", false));

        // Sin API Key configurada -> IllegalStateException
        ReflectionTestUtils.setField(jSearchRapidApiService, "rapidApiKey", "");
        assertThrows(IllegalStateException.class, () ->
                jSearchRapidApiService.buscarOfertas("Java Developer", 1, "ec", "all", "es", false));
    }

    /**
     * 2) Consulta mockeada: parseo, normalización de parámetros y errores HTTP.
     */
    @Test
    void consultaNormalizaParametrosYProcesaLaRespuesta() throws Exception {
        String jsonRespuesta = """
        {
          "status": "OK",
          "request_id": "req-987654",
          "data": [
            {
              "job_id": "job-001",
              "job_title": "Desarrollador Fullstack Spring Boot",
              "employer_name": "Tech Corp",
              "job_city": "Quevedo",
              "job_country": "EC"
            },
            {
              "job_id": "job-002",
              "job_title": "Desarrollador Frontend Angular",
              "employer_name": "InnovaSoft",
              "job_city": "Guayaquil",
              "job_country": "EC"
            }
          ]
        }
        """;

        when(httpResponseMock.statusCode()).thenReturn(200);
        when(httpResponseMock.body()).thenReturn(jsonRespuesta);
        when(httpClientMock.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(httpResponseMock);

        // Llamada con página > 3 (debe acotarse a 3) y país vacío (debe usar "us")
        JSearchResponseDTO resultado = jSearchRapidApiService.buscarOfertas(
                "Software Engineer", 10, null, null, "ES", true
        );

        assertNotNull(resultado);
        assertEquals("OK", resultado.getStatus());
        assertEquals("req-987654", resultado.getRequestId());
        assertEquals(3, resultado.getPage(), "Páginas mayores a 3 deben limitarse a 3");
        assertEquals("us", resultado.getCountry(), "País nulo debe normalizarse a 'us'");
        assertEquals("all", resultado.getDatePosted(), "Fecha nula debe normalizarse a 'all'");
        assertEquals(2, resultado.getData().size());
        assertEquals("job-001", resultado.getData().get(0).getJobId());

        // Verificar captura de URL en HttpRequest
        ArgumentCaptor<HttpRequest> requestCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClientMock).send(requestCaptor.capture(), any());
        assertTrue(requestCaptor.getValue().uri().toString().contains("page=3"));

        // Error HTTP 500 del servidor externo -> RuntimeException
        when(httpResponseMock.statusCode()).thenReturn(500);
        assertThrows(RuntimeException.class, () ->
                jSearchRapidApiService.buscarOfertas("Angular", 1, "ec", "all", "es", false));
    }
}
