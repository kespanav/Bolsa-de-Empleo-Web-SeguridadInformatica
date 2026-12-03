# 3.5.1 Informe de Pruebas de Regresión (IEEE 829 Test Summary Report)

**Proyecto:** Bolsa de Empleo Web — Universidad Técnica Estatal de Quevedo (UTEQ)  
**Código del Informe:** `INF-REG-2026-01`  
**Versión del Software:** `v1.0.0-SNAPSHOT` (Backend Spring Boot + PostgreSQL + Angular)  
**Fecha de Ejecución y Reporte:** 26 de Agosto de 2026  
**Líder Técnico / Responsable de QA:** Jeremy Jaramillo  
**Destinatario:** Comité Técnico de Titulación / Product Owner (Ing. Washington Chiriboga Casanova, Decano FCI - UTEQ)  
**Estado del Dictamen:** **APROBADO — CERTIFICADO (100% ÉXITO / CERO DEFECTOS)**

---

## 1. Resumen Ejecutivo (Executive Summary)

El presente informe documenta la ejecución, evaluación y resultados de la **Suite de Pruebas de Regresión Automatizadas** correspondiente al backend del sistema **Bolsa de Empleo Web UTEQ**.

Las pruebas de regresión fueron diseñadas para auditar la integridad de los **contratos de integración neurálgicos** entre los subsistemas de autenticación, administración de ofertas, procesamiento de postulaciones mediante Inteligencia Artificial (Gemini AI) y almacenamiento documental en la nube (Azure Blob Storage).

### Métricas Clave de la Evaluación:
- **Total de Pruebas de Regresión Ejecutadas:** 6 casos de prueba (`CPR-REG-01` al `CPR-REG-06`).
- **Casos Exitosos (Pass Rate):** **6 / 6 (100.0%)**.
- **Casos Fallidos / Errores (Failures / Errors):** **0 (0.0%)**.
- **Casos Omitidos (Skipped):** **0**.
- **Tiempo de Ejecución de la Suite de Regresión:** **5.347 segundos**.
- **Tasa de Regresión Global del Sistema:** **0.0%** (28/28 pruebas unitarias y de integración pasando en verde).
- **Dictamen de Calidad:** **APROBADO PARA PRODUCCIÓN**.

---

## 2. Objetivos y Alcance del Ciclo de Regresión

### 2.1 Objetivos
1. **Verificar la No-Degradación:** Comprobar que las recientes refactorizaciones en la capa de persistencia y controladores no alteraron los flujos funcionales previamente validados.
2. **Garantizar la Integridad Contractual:** Validar la comunicación síncrona y reactiva entre componentes dependientes (ej. moderación de ofertas con despacho de notificaciones, carga de CVs con análisis de IA y registro de usuarios con consumo atómico de OTPs).
3. **Validar la Resiliencia Operativa:** Evaluar el comportamiento del sistema ante caídas controladas de servicios externos (servidor de correos, almacenamiento en la nube, APIs de IA).

### 2.2 Alcance de los Contratos Auditados

```mermaid
graph LR
    subgraph Contrato1["1. Contrato Ofertas ↔ Validación"]
        OFE["Empresa: Publica Oferta (Pendiente)"] --> ADM["Admin: Modera Oferta (Aprobado)"]
        ADM --> NOT1["Notificaciones Bidireccionales"]
    end
    subgraph Contrato2["2. Contrato Postulación ↔ Revisión"]
        POST["Candidato: Sube CV (PDFBox + IA 85%)"] --> AZU["Azure Storage: URL Firmada SAS"]
        AZU --> REV["Reclutador: Evalúa Candidato (200 OK)"]
    end
    subgraph Contrato3["3. Contrato Registro ↔ Autenticación"]
        AUTH["AuthService: Emite OTP (6 dígitos)"] --> REG["Registro: Hash BCrypt + Alta DB"]
        REG --> EXP["Consumo Único + Bloqueo Reintentos"]
    end
```

---

## 3. Entorno de Pruebas y Herramientas

| Elemento | Especificación / Versión | Propósito |
|:---|:---|:---|
| **Sistema Operativo** | Windows 11 Pro (x64) | Entorno de desarrollo y ejecución de pruebas |
| **Java Development Kit** | OpenJDK 17.0.17 (Microsoft Build) | Runtime de compilación y ejecución |
| **Framework Base** | Spring Boot 4.0.1 / Spring Framework 6.x | Inyección de dependencias y servicios backend |
| **Motor de Pruebas** | JUnit Jupiter 5.10.x | Ejecución y parametrización de casos de prueba |
| **Framework de Mocking** | Mockito 5.x (`MockitoExtension`, `lenient()`) | Aislamiento de dependencias y auditoría de llamadas |
| **Automatizador / Runner** | Maven 3.9+ / Maven Surefire Plugin 3.5.4 | Orquestación y reporte automatizado de construcción |
| **Procesador de PDFs** | Apache PDFBox 3.0.4 | Extracción y validación estructural de documentos CV |
| **IDE / Test Explorer** | Visual Studio Code / Cursor IDE Test Runner | Visualización interactiva del árbol de ejecución |

---

## 4. Matriz de Resultados Detallada por Caso de Regresión

### Tabla 3.5.1-1. Resultados de Casos de Prueba de Regresión (CPR)

| ID Caso | Clase de Prueba :: Método | Requisitos | Resultado Esperado | Resultado Obtenido | Estado |
|:---:|:---|:---:|:---|:---|:---:|
| **CPR-REG-01** | `RegresionOfertasValidacionTest`<br>`::laEmpresaPublicaYElAdminValida` | RF-03<br>RF-04<br>RF-09 | Oferta creada en estado `Pendiente`; Admin aprueba y actualiza estado a `aprobado`, disparando notificación `oferta_aprobada`; oferta vencida es rechazada. | Invocación correcta de `registrarOferta`, `actualizarEstadoDirecto`, `crearYEnviarNotificacion` y bloqueo de ofertas expiradas. | **PASÓ** |
| **CPR-REG-02** | `RegresionOfertasValidacionTest`<br>`::lasValidacionesBloquean` | RF-03<br>RF-04<br>RNF-01 | Título en blanco, salarios invertidos, fecha de cierre pasada y cero vacantes lanzan `IllegalArgumentException` sin persistir ni notificar. | 4 excepciones capturadas de forma inmediata; cero escrituras en BD y cero notificaciones a administradores. | **PASÓ** |
| **CPR-REG-03** | `RegresionPostulacionRevisionTest`<br>`::delCvDelCandidatoALaEvaluacion` | RF-05<br>RF-06<br>RF-07<br>RF-10 | Extracción de PDF $\rightarrow$ Calificación de IA (85% match) $\rightarrow$ Azure Blob Storage $\rightarrow$ `registrarPostulacionPro` $\rightarrow$ Reclutador evalúa postulación con HTTP `200 OK`. | Tubería ejecutada íntegramente con datos mapeados, procediendo de la carga del documento a la evaluación corporativa. | **PASÓ** |
| **CPR-REG-04** | `RegresionPostulacionRevisionTest`<br>`::laRevisionConsultaLoQueLaPostulacionRegistro` | RF-06<br>RF-07<br>RNF-02 | Lista de postulantes retorna `200 OK`, perfil completo muestra URL SAS válida de CV, IDs inexistentes responden `404 NOT_FOUND` y listar mis postulaciones opera con éxito. | Consultas consistentes con el registro previo; manejo exacto de códigos de estado REST (200 / 404). | **PASÓ** |
| **CPR-REG-05** | `RegresionRegistroAutenticacionTest`<br>`::elCodigoEmitidoPorAutenticacion` | RF-01<br>RF-02<br>RNF-01 | Código OTP emitido permite registro (`201 CREATED`) con hash BCrypt `$2a$`; código consumido se destruye y el reuso retorna `400 BAD_REQUEST`. | Registro procesado con éxito; borrado del código verificado; bloqueo estricto ante ataque de repetición. | **PASÓ** |
| **CPR-REG-06** | `RegresionRegistroAutenticacionTest`<br>`::codigosIncorrectosYExpirados` | RF-01<br>RF-02<br>RNF-01 | Código inválido (`999999`) retorna `400`; reintento con código válido (`123456`) retorna `201`; código vencido (>5 min) retorna `400`. | Control de excepciones y caducidad temporal verificado en 3 escenarios secuenciales. | **PASÓ** |

---

## 5. Evidencias de Ejecución (Logs y Salidas del Sistema)

### 5.1 Registro de Salida de Maven Surefire (Consola)

```text
[INFO] Scanning for projects...
[INFO] --------------------------< com.example:demo >--------------------------
[INFO] Building demo 0.0.1-SNAPSHOT
[INFO] --------------------------------[ jar ]---------------------------------
[INFO] 
[INFO] --- compiler:3.14.1:compile (default-compile) @ demo ---
[INFO] Compiling 278 source files with javac [debug parameters release 17] to target\classes
[INFO] 
[INFO] --- compiler:3.14.1:testCompile (default-testCompile) @ demo ---
[INFO] Compiling 15 source files with javac [debug parameters release 17] to target\test-classes
[INFO] 
[INFO] --- surefire:3.5.4:test (default-test) @ demo ---
[INFO] Using auto detected provider org.apache.maven.surefire.junitplatform.JUnitPlatformProvider
[INFO] 
[INFO] -------------------------------------------------------
[INFO]  T E S T S
[INFO] -------------------------------------------------------
[INFO] Running com.example.demo.RegresionOfertasValidacionTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 4.196 s -- in com.example.demo.RegresionOfertasValidacionTest
[INFO] Running com.example.demo.RegresionPostulacionRevisionTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.470 s -- in com.example.demo.RegresionPostulacionRevisionTest
[INFO] Running com.example.demo.RegresionRegistroAutenticacionTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.681 s -- in com.example.demo.RegresionRegistroAutenticacionTest
[INFO] 
[INFO] Results:
[INFO] 
[INFO] Tests run: 6, Failures: 0, Errors: 0, Skipped: 0
[INFO] 
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] Total time:  27.781 s
[INFO] Finished at: 2026-08-26T13:10:59-05:00
[INFO] ------------------------------------------------------------------------
```

### 5.2 Estado Visual del Test Runner (VS Code / IDE)

El panel de testing confirma la ejecución limpia y simultánea de las **28 pruebas automatizadas del proyecto (21 unitarias de módulo, 6 de regresión contractual y 1 de carga de contexto)**:

```text
Testing:  28/28 Passed  (100% Green)
├── DemoApplicationTests (contextLoads) ............................ [PASSED]
├── ModuloAutenticacionTest (2/2) ................................... [PASSED]
├── ModuloBusquedaEmpleoTest (2/2) ................................. [PASSED]
├── ModuloGestionUsuariosTest (2/2) ................................ [PASSED]
├── ModuloOfertasTest (3/3) ........................................ [PASSED]
├── ModuloPerfilEmpresaTest (1/1) .................................. [PASSED]
├── ModuloPerfilProfesionalTest (2/2) .............................. [PASSED]
├── ModuloPostulacionesTest (3/3) .................................. [PASSED]
├── ModuloRegistroTest (2/2) ....................................... [PASSED]
├── ModuloRevisionPostulantesTest (1/1) ............................ [PASSED]
├── ModuloValidacionEmpresasTest (2/2) ............................. [PASSED]
├── ModuloValidacionOfertasTest (1/1) .............................. [PASSED]
├── RegresionOfertasValidacionTest (2/2) ........................... [PASSED]
├── RegresionPostulacionRevisionTest (2/2) ......................... [PASSED]
└── RegresionRegistroAutenticacionTest (2/2) ....................... [PASSED]
```

---

## 6. Análisis de Riesgos y Evaluación de Impacto Residual

| Riesgo Técnico Identificado | Nivel de Riesgo | Impacto | Mitigación Validada en la Regresión |
|:---|:---:|:---:|:---|
| **Ruptura de comunicación asíncrona por fallo en servidor de correos (SMTP)** | Bajo | Medio | Se verificó mediante `assertDoesNotThrow` en `ModuloValidacionOfertasTest` y `RegresionOfertasValidacionTest` que la falla de notificación no revierte el cambio de estado de la oferta en la base de datos. |
| **Inyección de documentos corruptos o sin texto legible en postulación** | Bajo | Alto | `IPdfService` y `GeminiAiService` rechazan con `IllegalArgumentException` antes de iniciar la subida a Azure, protegiendo el almacenamiento y la integridad de datos. |
| **Ataques de repetición (*Replay Attacks*) con códigos OTP en el registro** | Muy Bajo | Crítico | Se verificó que `AuthService.borrarCodigo()` destruye atómicamente el código al procesar el HTTP 201, bloqueando cualquier segundo intento con HTTP 400. |
| **Modificación o reapertura de ofertas en fechas pasadas** | Bajo | Alto | Validación de fecha `fechaCierre.isBefore(LocalDate.now())` bloquea de forma mandatoria la transición de estados con `RuntimeException`. |

---

## 7. Dictamen Final y Certificación de Calidad

Habiendo ejecutado la totalidad del plan de pruebas de regresión bajo los estándares **IEEE 829** e **IEEE 1028**, se certifica lo siguiente:

1. **Cero Defectos Abiertos:** No se detectaron fallos de regresión, bloqueos de hilos ni inconsistencias de tipos de datos en los contratos evaluados.
2. **Estabilidad Integral del Backend:** Los flujos críticos entre la publicación por empresas, la moderación administrativa, la postulación con IA y la seguridad de acceso se encuentran 100% operativos y coordinados.
3. **Aprobación de Pase:** El software cumple con el criterio de aceptación técnica del 100% de pruebas exitosas y está calificado para su despliegue en el ambiente de producción de la **Universidad Técnica Estatal de Quevedo (UTEQ)**.

---

### Firmas de Responsabilidad

| Elaborado por: | Revisado y Aprobado por: |
|:---:|:---:|
| <br><br>____________________________________<br>**Jeremy Jaramillo**<br>Líder Técnico & Aseguramiento de Calidad (QA)<br>Bolsa de Empleo Web — UTEQ | <br><br>____________________________________<br>**Ing. Washington Chiriboga Casanova**<br>Product Owner / Decano FCI<br>Universidad Técnica Estatal de Quevedo |
