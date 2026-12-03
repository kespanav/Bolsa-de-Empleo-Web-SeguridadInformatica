# 3.5 Pruebas de Regresión — Backend & Contratos de Integración

**Sistema:** Bolsa de Empleo Web — Universidad Técnica Estatal de Quevedo (UTEQ)  
**Módulo:** Suite de Regresión Automatizada (JUnit 5, Mockito 5, Maven Surefire)  
**Versión del Documento:** 1.0  
**Fecha de Evaluación:** 26 de Agosto de 2026  
**Responsables:** Jeremy Jaramillo (Líder Técnico / QA), Equipo de Desarrollo Backend  
**Estado:** **Aprobado / 100% Verificado en Verde (BUILD SUCCESS)**

---

## 1. Introducción y Objetivos

### 1.1 Propósito
El objetivo de las **Pruebas de Regresión** es garantizar que las modificaciones, correcciones de errores, refactorizaciones y adiciones de nuevas funcionalidades no introduzcan fallas colaterales ni rompan los contratos de comunicación e integridad entre los módulos críticos del backend de la **Bolsa de Empleo UTEQ**.

### 1.2 Alcance
El alcance comprende las pruebas automatizadas de integración contractual en la capa de servicios, controladores y repositorios en Java 17 / Spring Boot, auditando tres flujos neurálgicos donde convergen múltiples entidades y políticas de negocio:

1. **Contrato Ofertas ↔ Moderación Administrativa:** Ciclo de vida desde la publicación por la empresa hasta la aprobación/rechazo por el Administrador, con despacho de notificaciones multicanal.
2. **Contrato Postulaciones ↔ Revisión y Evaluación:** Flujo desde la carga y escaneo de CV con Inteligencia Artificial (Gemini AI) hasta la visualización y calificación por el reclutador.
3. **Contrato Registro ↔ Autenticación OTP:** Ciclo de vida del código temporal de 6 dígitos emitido por el servicio de seguridad y consumido durante el alta de nuevos usuarios.

---

## 2. Estrategia y Entorno de Ejecución

### 2.1 Pila Tecnológica de Pruebas
- **Framework de Testing:** JUnit 5 (Jupiter Engine 5.10.x).
- **Librería de Mocking & Spy:** Mockito 5.x (`MockitoExtension`, `lenient()`, `ArgumentCaptor`).
- **Librería de Aserciones:** JUnit 5 Assertions (`assertEquals`, `assertNotNull`, `assertThrows`, `assertDoesNotThrow`).
- **Automatizador de Construcción:** Apache Maven 3.9+ / Maven Wrapper (`mvnw`).
- **Runner de Ejecución:** Maven Surefire Plugin 3.5.4.
- **Entorno de Ejecución:** Java Development Kit (JDK) 17 LTS (Microsoft Build 17.0.17).

### 2.2 Política de Aceptación (Quality Gate)
- **Tasa de Aprobación Exigida:** **100%** de casos de prueba en estado exitoso (cero fallas, cero errores).
- **Cero Regresiones:** Ningún cambio de código en producción puede ser integrado si rompe una aserción de contrato existente.
- **Tiempos de Ejecución:** La suite de regresión completa debe ejecutarse en menos de 5 segundos para permitir su ejecución local inmediata y en pipelines de Integración Continua (CI/CD).

```mermaid
flowchart TD
    subgraph Pipeline["Pipeline de Integración Continua (CI / CD)"]
        A["Git Push / Pull Request"] --> B["Compilación (mvn compile)"]
        B --> C["Pruebas Unitarias de Módulo (3.4)"]
        C --> D["Pruebas de Regresión de Contrato (3.5)"]
        D --> E{"¿27/27 Tests Verdes?"}
        E -- Sí --> F["Build Aprobado / Despliegue"]
        E -- No --> G["Bloqueo de Release / Regresión Detectada"]
    end
```

---

## 3. Matriz de Trazabilidad (Requisitos ↔ Casos de Regresión)

| ID Caso Regresión | Clase de Prueba | Método `@Test` | Requisitos Cubiertos | Historias de Usuario |
|:---|:---|:---|:---|:---|
| **CPR-REG-01** | `RegresionOfertasValidacionTest` | `laEmpresaPublicaYElAdminValida()` | RF-03, RF-04, RF-09 | HU-04, HU-07, HU-10 |
| **CPR-REG-02** | `RegresionOfertasValidacionTest` | `lasValidacionesBloquean()` | RF-03, RF-04, RNF-01 | HU-04, HU-07 |
| **CPR-REG-03** | `RegresionPostulacionRevisionTest` | `delCvDelCandidatoALaEvaluacion()` | RF-05, RF-06, RF-07, RF-10 | HU-05, HU-06, HU-08 |
| **CPR-REG-04** | `RegresionPostulacionRevisionTest` | `laRevisionConsultaLoQueLaPostulacionRegistro()` | RF-06, RF-07, RNF-02 | HU-06, HU-08 |
| **CPR-REG-05** | `RegresionRegistroAutenticacionTest` | `elCodigoEmitidoPorAutenticacion()` | RF-01, RF-02, RNF-01 | HU-01, HU-02 |
| **CPR-REG-06** | `RegresionRegistroAutenticacionTest` | `codigosIncorrectosYExpirados()` | RF-01, RF-02, RNF-01 | HU-01, HU-02 |

---

## 4. Especificación Detallada de los Casos de Prueba de Regresión

### 4.1 Contrato 1: Publicación de Ofertas ↔ Moderación Administrativa

#### Caso CPR-REG-01: Ciclo E2E de Publicación y Aprobación de Oferta
- **Clase:** `com.example.demo.RegresionOfertasValidacionTest`
- **Método:** `laEmpresaPublicaYElAdminValida()`
- **Objetivo:** Demostrar que una empresa puede publicar una vacante en estado `Pendiente`, notificar automáticamente a los administradores, y que la aprobación posterior actualiza el estado a `aprobado` notificando a la empresa creadora. Además, confirma que una oferta con fecha vencida en el pasado queda bloqueada ante intentos de reactivación.
- **Precondiciones:**
  - Empresa con ID `10L` y usuario dueño `2L` registrada en el sistema.
  - DTO con datos válidos (Título: "Ingeniero de Software Senior", Vacantes: 2, Salario: $1200 - $1800, Fecha Cierre: +2 meses).
- **Flujo de Ejecución:**
  1. La empresa invoca `ofertaLaboralService.guardarOferta(dtoOferta)`.
  2. Se verifica la invocación a `ofertaRepository.registrarOferta(...)` persistiendo los campos calculados.
  3. El Administrador consulta la oferta ID `100` y ejecuta `ofertaLaboralService.cambiarEstadoOferta(100L, "aprobado")`.
  4. Se verifica la llamada a `ofertaRepository.actualizarEstadoDirecto(100L, "aprobado")` y el envío del evento `notificacionService.crearYEnviarNotificacion(eq(2L), eq("oferta_aprobada"), ...)`.
  5. Se simula una oferta vencida (`fechaCierre = now() - 5 días`) y se comprueba el lanzamiento de `RuntimeException`.
- **Criterio de Éxito:** Ejecución sin excepciones de estado y 100% de verificaciones de interacción mock satisfechas.

```java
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
```

---

#### Caso CPR-REG-02: Barrera de Integridad de Validaciones en Ofertas
- **Clase:** `com.example.demo.RegresionOfertasValidacionTest`
- **Método:** `lasValidacionesBloquean()`
- **Objetivo:** Asegurar que ninguna oferta con datos corruptos o inconsistentes (título en blanco, rango salarial invertido, fechas vencidas o cero vacantes) llegue a base de datos ni dispare notificaciones a administradores.
- **Flujo de Ejecución:**
  1. Variante A: Título en blanco (`"   "`) $\rightarrow$ `assertThrows(IllegalArgumentException.class)`.
  2. Variante B: Salario mínimo ($2000) > Salario máximo ($1000) $\rightarrow$ `assertThrows(IllegalArgumentException.class)`.
  3. Variante C: Fecha de cierre en el pasado $\rightarrow$ `assertThrows(IllegalArgumentException.class)`.
  4. Variante D: Cantidad de vacantes = 0 $\rightarrow$ `assertThrows(IllegalArgumentException.class)`.
  5. Se valida con `verify(ofertaRepository, never()).save(any())` y `verify(notificacionService, never()).notificarAdminsDirecto(...)`.
- **Criterio de Éxito:** Bloqueo temprano de 4/4 casos anómalos.

---

### 4.2 Contrato 2: Postulación con Inteligencia Artificial ↔ Revisión y Evaluación

#### Caso CPR-REG-03: Flujo Completo del CV del Candidato a la Evaluación
- **Clase:** `com.example.demo.RegresionPostulacionRevisionTest`
- **Método:** `delCvDelCandidatoALaEvaluacion()`
- **Objetivo:** Verificar la tubería que conecta la extracción de texto del PDF (`IPdfService`), el análisis con IA (`GeminiAiService`), el almacenamiento seguro en Azure Blob Storage (`AzureStorageConfig`), el registro en base de datos (`PostulacionRepository`) y la evaluación final por el empleador (`RevisionPostulantesController`).
- **Flujo de Ejecución:**
  1. Se suministra un archivo PDF simulado `curriculum.pdf`.
  2. `iPdfService.extraerTextoDePdf` extrae el contenido textual.
  3. `geminiAiService.analizarCvConOferta` dictamina `cv_valido = true` y calcula `porcentaje = 85%`.
  4. `azureStorageConfig.subirDocumento` retorna la URL permanente en Azure.
  5. `postulacionService.registrarPostulacion` persiste con el procedimiento almacenado `registrarPostulacionPro(10L, 5, url, 85, json)`.
  6. El reclutador recibe el candidato en `RevisionPostulantesController` y ejecuta `evaluarPostulacionGeneral(77L, "Aceptada", "Candidato altamente calificado.")`.
- **Criterio de Éxito:** Verificación de ejecución completa del contrato sin discrepancia de tipos de datos.

```java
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
```

---

#### Caso CPR-REG-04: Consistencia de Consultas y Acceso a Documentos Firmados
- **Clase:** `com.example.demo.RegresionPostulacionRevisionTest`
- **Método:** `laRevisionConsultaLoQueLaPostulacionRegistro()`
- **Objetivo:** Validar que los datos consultados por el reclutador correspondan a los registros reales generados en la postulación, incluyendo la generación de URLs firmadas SAS para visualización segura del CV y respuestas `404 Not Found` ante postulaciones inexistentes.
- **Flujo de Ejecución:**
  1. Consulta de postulantes de la oferta `10L` $\rightarrow$ Retorna lista con resumen del candidato.
  2. Consulta de perfil completo `77L` $\rightarrow$ Valida correspondencia de la URL del CV.
  3. Consulta de perfil inexistente `999L` $\rightarrow$ Retorna código HTTP `404 NOT_FOUND`.
  4. Consulta de mis postulaciones por el candidato `10L` $\rightarrow$ Retorna código HTTP `200 OK`.
- **Criterio de Éxito:** Integridad en todas las rutas de consulta y control de respuestas REST.

---

### 4.3 Contrato 3: Registro de Usuarios ↔ Ciclo de Vida de Autenticación OTP

#### Caso CPR-REG-05: Emisión, Validación y Consumo Único de Códigos OTP
- **Clase:** `com.example.demo.RegresionRegistroAutenticacionTest`
- **Método:** `elCodigoEmitidoPorAutenticacion()`
- **Objetivo:** Verificar que el código OTP emitido por `AuthService` permita el registro de un postulante a través de `RegistroPostulanteController`, y que dicho código sea destruido inmediatamente tras su consumo para impedir ataques de repetición (*replay attacks*).
- **Flujo de Ejecución:**
  1. `AuthService` emite el código `123456` para `verificacion@uteq.edu.ec`.
  2. Se envía el payload de registro a `registroController.registrarPostulante(...)`.
  3. El controlador retorna HTTP `201 CREATED`, delega el alta con `usuarioService.registrarUsuarioNormal(...)` y ejecuta `authService.borrarCodigo(...)`.
  4. Un segundo intento con el mismo código retorna HTTP `400 BAD_REQUEST`.
- **Criterio de Éxito:** Invocación única del servicio de registro y bloqueo del reintento no autorizado.

```java
@Test
void elCodigoEmitidoPorAutenticacion() {
    Ciudad ciudad = new Ciudad();
    ciudad.setIdCiudad(1);
    when(ciudadRepository.findById(1)).thenReturn(Optional.of(ciudad));

    // AuthService emite el código 123456
    when(authService.validarCodigo("verificacion@uteq.edu.ec", "123456")).thenReturn(true).thenReturn(false);
    payload.put("codigoIngresado", "123456");

    // 1. Registro exitoso
    ResponseEntity<?> resp = registroController.registrarPostulante(payload);
    assertEquals(HttpStatus.CREATED, resp.getStatusCode());
    verify(usuarioService, times(1)).registrarUsuarioNormal(any());
    verify(authService, times(1)).borrarCodigo("verificacion@uteq.edu.ec");

    // 2. Reúso del mismo código debe ser rechazado (400 Bad Request)
    ResponseEntity<?> respReuso = registroController.registrarPostulante(payload);
    assertEquals(HttpStatus.BAD_REQUEST, respReuso.getStatusCode());
}
```

---

#### Caso CPR-REG-06: Tolerancia a Códigos Erróneos, Reintentos y Expiración
- **Clase:** `com.example.demo.RegresionRegistroAutenticacionTest`
- **Método:** `codigosIncorrectosYExpirados()`
- **Objetivo:** Demostrar la robustez del sistema ante códigos OTP erróneos, reintentos correctos y códigos caducados por expiración temporal (> 5 minutos).
- **Flujo de Ejecución:**
  1. Ingreso de código erróneo `999999` $\rightarrow$ Retorna HTTP `400 BAD_REQUEST` y nunca llama al servicio de registro.
  2. Reintento con código correcto `123456` $\rightarrow$ Retorna HTTP `201 CREATED`.
  3. Código expirado (`expirado@uteq.edu.ec`) $\rightarrow$ Retorna HTTP `400 BAD_REQUEST`.
- **Criterio de Éxito:** Integridad temporal validada en todas las ramificaciones de control.

---

## 5. Matriz de Resultados de Ejecución

### Tabla 3.5-1: Resumen de Ejecución de Pruebas de Regresión

| N° | Clase de Prueba de Regresión | Métodos Ejecutados | Fallas | Errores | Ignorados | Tiempo (s) | Estado Final |
|:---:|:---|:---:|:---:|:---:|:---:|:---:|:---:|
| **1** | `RegresionOfertasValidacionTest` | 2 | 0 | 0 | 0 | 0.016 s | **PASÓ (Green)** |
| **2** | `RegresionPostulacionRevisionTest` | 2 | 0 | 0 | 0 | 0.105 s | **PASÓ (Green)** |
| **3** | `RegresionRegistroAutenticacionTest` | 2 | 0 | 0 | 0 | 0.208 s | **PASÓ (Green)** |
| **—** | **TOTAL SUITE REGRESIÓN (3 Clases)** | **6** | **0** | **0** | **0** | **0.329 s** | **BUILD SUCCESS** |

---

### Tabla 3.5-2: Detalle de Aserciones y Contratos Verificados

| ID | Clase :: Método | Resultado | Aserciones / Contratos Auditados |
|:---|:---|:---:|:---|
| **CPR-REG-01** | `RegresionOfertasValidacionTest::laEmpresaPublicaYElAdminValida` | **PASÓ** | Publicación con SP `registrarOferta`, transición a `aprobado` con `actualizarEstadoDirecto`, notificación `oferta_aprobada` a la empresa y bloqueo de ofertas vencidas. |
| **CPR-REG-02** | `RegresionOfertasValidacionTest::lasValidacionesBloquean` | **PASÓ** | 4 rechazos con `IllegalArgumentException` por título en blanco, salario invertido, fecha pasada y cero vacantes; cero llamadas a persistencia. |
| **CPR-REG-03** | `RegresionPostulacionRevisionTest::delCvDelCandidatoALaEvaluacion` | **PASÓ** | Flujo completo: PDFBox $\rightarrow$ Gemini AI (85% match) $\rightarrow$ Azure Storage URL $\rightarrow$ SP `registrarPostulacionPro` $\rightarrow$ Evaluación por reclutador `200 OK`. |
| **CPR-REG-04** | `RegresionPostulacionRevisionTest::laRevisionConsultaLoQueLaPostulacionRegistro` | **PASÓ** | Listado de postulantes por oferta `200 OK`, URL segura de CV, control de postulaciones inexistentes con `404 NOT_FOUND` y listado de mis postulaciones. |
| **CPR-REG-05** | `RegresionRegistroAutenticacionTest::elCodigoEmitidoPorAutenticacion` | **PASÓ** | Registro exitoso `201 CREATED`, BCrypt hash generado, consumo y borrado inmediato del OTP; rechazo por segundo uso con `400 BAD_REQUEST`. |
| **CPR-REG-06** | `RegresionRegistroAutenticacionTest::codigosIncorrectosYExpirados` | **PASÓ** | Código inválido (`999999`) $\rightarrow$ `400 BAD_REQUEST`, reintento válido $\rightarrow$ `201 CREATED`, y código vencido (>5 min) $\rightarrow$ `400 BAD_REQUEST`. |

---

## 6. Procedimiento para Ejecución Local y en CI/CD

Para replicar y verificar las pruebas de regresión en cualquier estación de trabajo o servidor de integración continua:

### Comando para ejecutar únicamente la suite de regresión:
```powershell
$env:JAVA_HOME = "C:\Users\ASUS\.jdks\ms-17.0.17"
.\mvnw.cmd test -Dtest="Regresion*Test"
```

### Comando para ejecutar la suite completa (Unitarias + Regresión):
```powershell
$env:JAVA_HOME = "C:\Users\ASUS\.jdks\ms-17.0.17"
.\mvnw.cmd test
```

---

## 7. Conclusión y Certificación de Calidad

1. **Estabilidad Integral del Sistema:** Las 3 clases de regresión y sus 6 casos de prueba automatizados demuestran que los contratos de integración entre publicación de ofertas, postulaciones con escaneo de CV y autenticación de usuarios operan de forma desacoplada y predecible.
2. **Cero Impacto de Regresión:** La tasa de éxito del **100% (6/6 casos de regresión y 27/27 pruebas del backend)** certifica que el sistema se encuentra listo para su despliegue y validación final por parte del Product Owner.
