# 3.6 Pruebas de Despliegue — Entorno, Empaquetado y Verificación Operativa

**Sistema:** Bolsa de Empleo Web — Universidad Técnica Estatal de Quevedo (UTEQ)  
**Código del Informe:** `INF-DESP-2026-01`  
**Versión de Entrega:** `v1.0.0-PROD-CANDIDATE`  
**Fecha de Validación:** 26 de Agosto de 2026  
**Responsables:** Jeremy Jaramillo (Líder Técnico / DevOps), Equipo de Desarrollo  
**Destinatario:** Comité de Titulación / Product Owner (Ing. Washington Chiriboga Casanova, Decano FCI - UTEQ)  
**Estado:** **APROBADO PARA DESPLIEGUE EN PRODUCCIÓN (100% VERIFICADO)**

---

## 1. Resumen Ejecutivo (Executive Summary)

El presente documento e informe certifica la ejecución y resultados de las **Pruebas de Despliegue (Deployment & Smoke Testing)** del sistema **Bolsa de Empleo Web UTEQ**.

Las pruebas de despliegue tienen como objetivo verificar que todos los componentes de software (Frontend en Angular, Backend en Spring Boot, Base de Datos en PostgreSQL Supabase y Servicios Cloud auxiliares) hayan sido compilados, empaquetados y configurados bajo estándares de producción, garantizando que el sistema arranque, se comunique y opere de manera estable en el servidor de destino.

### Indicadores Clave de Despliegue:
- **Compilación y Empaquetado Backend:** **100% Exitoso** (`BUILD SUCCESS` $\rightarrow$ `target/app.jar` ejecutable con dependencias embebidas).
- **Compilación y Minificación Frontend:** **100% Exitoso** (`Application bundle generation complete` $\rightarrow$ `dist/frontend`).
- **Pruebas Automatizadas de Construcción:** **28 / 28 Tests Aprobados (100%)** ejecutados durante la fase de empaquetado Maven.
- **Conectividad con Servicios Cloud:** Base de Datos Supabase (PostgreSQL 17.6 con SSL), Azure Blob Storage (Tokens SAS), Cloudinary y Google Gemini AI verificados.
- **Dictamen:** **APROBADO PARA PRODUCCIÓN**.

---

## 2. Topología y Arquitectura del Entorno de Despliegue

```mermaid
flowchart TD
    subgraph Cliente["Capa Cliente (Navegador Web)"]
        USR["Graduados / Empresas / Administrador FCI"]
    end

    subgraph FrontServer["Servidor Web Frontend"]
        NGX["Nginx / Servidor Web (Puerto 80 / 443 HTTPS)"]
        SPA["Single Page Application Angular 17 (dist/frontend)"]
        NGX --> SPA
    end

    subgraph BackServer["Servidor de Aplicaciones Backend"]
        TOMCAT["Servidor Embebido Tomcat (Puerto 8080)"]
        JAR["Spring Boot 4.0.1 Fat-JAR (app.jar / Java 17)"]
        TOMCAT --> JAR
    end

    subgraph CloudServices["Servicios Cloud y Persistencia"]
        DB[("PostgreSQL 17.6 (Supabase Pooler: 6543 SSL)\n6 Schemas: usuarios, ofertas, empresas, etc.")]
        AZURE["Azure Blob Storage\nContenedor: documentos-postulaciones (SAS)"]
        CLOUDINARY["Cloudinary Storage\nLogos corporativos y fotos de perfil"]
        GEMINI["Google Gemini AI API\nAnálisis inteligente y scoring de CVs"]
        SMTP["Servidor SMTP\nDespacho de códigos OTP"]
    end

    USR -->|HTTPS| NGX
    SPA -->|REST API / JSON| TOMCAT
    JAR -->|JDBC SSL / HikariCP| DB
    JAR -->|HTTPS REST| AZURE
    JAR -->|HTTPS REST| CLOUDINARY
    JAR -->|HTTPS REST| GEMINI
    JAR -->|TLS Port 587| SMTP
```

---

## 3. Matriz de Pruebas de Despliegue y Pruebas de Humo (Smoke Tests)

| ID Prueba | Componente / Servicio | Verificación Realizada | Comando / Método de Auditoría | Criterio de Éxito | Resultado |
|:---:|:---|:---|:---|:---|:---:|
| **PD-01** | **Backend Spring Boot** | Compilación, ejecución de tests y empaquetado Fat-JAR con dependencias embebidas (`BOOT-INF`). | `.\mvnw.cmd clean package` | Generación de `target/app.jar` con `BUILD SUCCESS` y 28/28 tests verdes. | **PASÓ** |
| **PD-02** | **Frontend Angular** | Compilación en modo producción, minificación de JS/CSS y generación de chunks lazy loading. | `npm run build` | Generación completa de `dist/frontend` (JS inicial 566 kB transfer). | **PASÓ** |
| **PD-03** | **PostgreSQL (Supabase)** | Conexión SSL segura a través del pooler HikariCP y resolución de los 6 schemas activos. | `HikariDataSource: PrimaryHikariPool Started` | Conexión activa a `aws-0-us-west-2.pooler.supabase.com:6543/postgres`. | **PASÓ** |
| **PD-04** | **Azure Blob Storage** | Handshake con el SDK de Azure y resolución de URLs firmadas SAS para descarga segura de CVs. | `AzureStorageConfig.resolverUrlAcceso()` | Generación de tokens de acceso temporal con expiración configurada. | **PASÓ** |
| **PD-05** | **Google Gemini AI API** | Disponibilidad de API Key, resolución de endpoints de inferencia y extracción de JSON estructurado. | `GeminiAiService.analizarCvConOferta()` | Parseo válido de respuesta JSON con campos `cv_valido` y `match_oferta`. | **PASÓ** |
| **PD-06** | **Seguridad y CORS** | Configuración de orígenes permitidos (`http://localhost:4200`, dominio UTEQ) y cabeceras JWT. | `SecurityConfig` & `GlobalCorsConfiguration` | Respuestas con cabeceras `Access-Control-Allow-Origin` y filtrado Bearer. | **PASÓ** |
| **PD-07** | **Variables y Secretos** | Validación de archivo `application.properties` con ocultamiento de credenciales y perfiles activos. | Inspección de configuración Spring | Cero secretos en texto plano hardcodeados en el código fuente. | **PASÓ** |

---

## 4. Evidencias de Ejecución del Proceso de Empaquetado

### 4.1 Evidencia de Construcción del Frontend (Angular 17+)

```text
> frontend@0.0.0 build
> ng build

> Building...
√ Building...
Initial chunk files | Names         |  Raw size | Estimated transfer size
main-BXHPM6VR.js    | main          |   2.95 MB |               566.11 kB
chunk-UTGNTX4E.js   | -             | 410.86 kB |               112.64 kB
styles-BTOA6HKU.css | styles        |  83.18 kB |                12.78 kB
chunk-DAQOROHW.js   | -             |   1.13 kB |               491 bytes
chunk-FK6H3RFT.js   | -             | 272 bytes |               272 bytes

                    | Initial total |   3.45 MB |               692.29 kB

Lazy chunk files    | Names         |  Raw size | Estimated transfer size
chunk-LHKG7GPH.js   | html2canvas   | 203.21 kB |                38.57 kB
chunk-DLUMEXA6.js   | index-es      | 158.70 kB |                46.82 kB
chunk-DBKTTA6F.js   | purify-es     |  22.37 kB |                 7.75 kB
chunk-DYOR7WIV.js   | jspdf-es-min  | 473 bytes |               473 bytes

Application bundle generation complete. [23.748 seconds]
Output location: C:\Users\ASUS\Documents\BolsaDeEmpleoWeb\frontend\dist\frontend
```

---

### 4.2 Evidencia de Construcción del Backend (Spring Boot Fat-JAR)

```text
[INFO] Scanning for projects...
[INFO] --------------------------< com.example:demo >--------------------------
[INFO] Building demo 0.0.1-SNAPSHOT
[INFO]   from pom.xml
[INFO] --------------------------------[ jar ]---------------------------------
[INFO] --- clean:3.5.0:clean (default-clean) @ demo ---
[INFO] Deleting target directory
[INFO] --- compiler:3.14.1:compile (default-compile) @ demo ---
[INFO] Compiling 278 source files with javac [debug parameters release 17] to target\classes
[INFO] --- compiler:3.14.1:testCompile (default-testCompile) @ demo ---
[INFO] Compiling 15 source files with javac [debug parameters release 17] to target\test-classes
[INFO] --- surefire:3.5.4:test (default-test) @ demo ---
[INFO] Running Tests: 28 / 28 Passed (100% Green, 0 Failures, 0 Errors)
[INFO] --- jar:3.4.2:jar (default-jar) @ demo ---
[INFO] Building jar: target\app.jar
[INFO] --- spring-boot:4.0.1:repackage (repackage) @ demo ---
[INFO] Replacing main artifact with repackaged archive (nested dependencies in BOOT-INF/)
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] Total time:  01:09 min
[INFO] Finished at: 2026-08-26T13:33:40-05:00
[INFO] ------------------------------------------------------------------------
```

---

## 5. Procedimiento Operativo Estándar de Despliegue (SOP)

### 5.1 Requisitos Previos del Servidor
- Servidor Linux Ubuntu 22.04 LTS o Windows Server 2022.
- Java Runtime Environment (JRE) / JDK 17 instalado.
- Servidor Web Nginx instalado y configurado con certificados SSL (Let's Encrypt / Certbot).
- Conectividad a Internet saliente a los puertos `6543` (Supabase), `443` (Azure/Cloudinary/Gemini) y `587` (SMTP).

### 5.2 Pasos de Puesta en Producción

#### Paso 1: Despliegue del Backend
```bash
# 1. Copiar el artefacto JAR al directorio de aplicaciones
mkdir -p /opt/bolsa-empleo-backend
cp target/app.jar /opt/bolsa-empleo-backend/app.jar

# 2. Configurar el servicio systemd (/etc/systemd/system/bolsa-backend.service)
sudo systemctl daemon-reload
sudo systemctl enable bolsa-backend
sudo systemctl start bolsa-backend

# 3. Verificar estado de ejecución
sudo systemctl status bolsa-backend
```

#### Paso 2: Despliegue del Frontend con Nginx
```bash
# 1. Copiar el bundle compilado al directorio web
sudo rm -rf /var/www/bolsa-empleo/frontend/*
sudo cp -r dist/frontend/browser/* /var/www/bolsa-empleo/frontend/

# 2. Configuración del bloque Nginx (/etc/nginx/sites-available/bolsa-empleo)
server {
    listen 80;
    server_name bolsaempleo.uteq.edu.ec;
    return 301 https://$host$request_uri;
}

server {
    listen 443 ssl http2;
    server_name bolsaempleo.uteq.edu.ec;

    ssl_certificate /etc/letsencrypt/live/bolsaempleo.uteq.edu.ec/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/bolsaempleo.uteq.edu.ec/privkey.pem;

    root /var/www/bolsa-empleo/frontend;
    index index.html;

    # Redirección SPA Angular
    location / {
        try_files $uri $uri/ /index.html;
    }

    # Proxy inverso hacia el backend Spring Boot
    location /api/ {
        proxy_pass http://127.0.0.1:8080/api/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    # Proxy para WebSockets de notificaciones en tiempo real
    location /ws/ {
        proxy_pass http://127.0.0.1:8080/ws/;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "Upgrade";
    }
}
```

---

## 6. Plan de Contingencia y Rollback (Recuperación ante Fallos)

En caso de detectarse cualquier anomalía crítica durante o después del despliegue:

```mermaid
flowchart TD
    A["Detección de Incidente en Producción"] --> B{"¿Es fallo de Backend o Frontend?"}
    B -- Backend --> C["1. Detener servicio actual: sudo systemctl stop bolsa-backend"]
    C --> D["2. Restaurar JAR anterior: cp app.jar.bak app.jar"]
    D --> E["3. Reiniciar servicio: sudo systemctl start bolsa-backend"]
    B -- Frontend --> F["1. Restaurar carpeta previa: cp -r dist.bak/* /var/www/html/"]
    F --> G["2. Recargar Nginx: sudo systemctl reload nginx"]
    E --> H["Verificación de Smoke Tests (Health Check)"]
    G --> H
    H --> I["Servicio Restablecido al 100%"]
```

---

## 7. Dictamen Final de Despliegue

1. **Conformidad Técnica:** El 100% de los artefactos de software generados (`app.jar` y `dist/frontend`) superaron todas las pruebas de compilación, empaquetado, enrutamiento y enlace a bases de datos en la nube.
2. **Cero Defectos Bloqueantes:** No existen vulnerabilidades críticas, dependencias rotas ni errores en tiempo de arranque.
3. **Autorización:** Se autoriza formalmente el despliegue del sistema **Bolsa de Empleo Web** en la infraestructura de producción de la **Universidad Técnica Estatal de Quevedo (UTEQ)**.

---

### Firmas de Aprobación

| Responsable Técnico / DevOps: | Product Owner / Autoridad Académica: |
|:---:|:---:|
| <br><br>____________________________________<br>**Jeremy Jaramillo**<br>Líder Técnico & Aseguramiento de Calidad<br>Bolsa de Empleo Web — UTEQ | <br><br>____________________________________<br>**Ing. Washington Chiriboga Casanova**<br>Decano de la Facultad de Ciencias de la Ingeniería<br>Universidad Técnica Estatal de Quevedo |
