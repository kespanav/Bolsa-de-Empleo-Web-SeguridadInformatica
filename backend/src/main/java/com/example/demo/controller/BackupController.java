package com.example.demo.controller;

import com.example.demo.dto.SiemEventoDTO;
import com.example.demo.model.ConfiguracionBackup;
import com.example.demo.model.HistorialBackup;
import com.example.demo.model.Usuario;
import com.example.demo.repository.UsuarioRepository;
import com.example.demo.service.BackupAutomatizacionService;
import com.example.demo.service.DatabaseBackupService;
import com.example.demo.service.SiemEventoService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.io.File;
import java.util.List;
import java.util.Map;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/seguridad")
@CrossOrigin(origins = "http://localhost:4200")
public class BackupController {

    private final DatabaseBackupService backupService;
    private final BackupAutomatizacionService backupAutomatizacionService;
    private final UsuarioRepository usuarioRepository;
    private final SiemEventoService siem;

    private Usuario usuarioActual(Authentication auth) {
        return usuarioRepository.findByCorreo(auth.getName()).orElse(null);
    }

    private void registrarRestauracion(HttpServletRequest request, String detalle, boolean exito) {
        siem.registrar(siem.desde(request, SiemEventoDTO.BD, "RESTAURACION", "Restauración de base de datos")
                .resultado(exito ? SiemEventoDTO.EXITOSO : SiemEventoDTO.FALLIDO).detalle(detalle).build());
    }

    /** Nombre simple de un .zip: sin rutas, para no escribir fuera de la carpeta temporal. */
    private static boolean nombreValido(String nombre) {
        return nombre != null && nombre.endsWith(".zip") && !nombre.contains("..")
                && nombre.chars().noneMatch(c -> c == '/' || c == '\\' || c == ':' || c == '%' || c < 32);
    }

    @PostMapping("/backup/descargar")
    public ResponseEntity<Resource> descargarRespaldo(Authentication auth) {
        Usuario usuario = usuarioActual(auth);
        Long idUsuario = usuario != null ? usuario.getIdUsuario() : null;
        try {
            DatabaseBackupService.BackupResult resultado = backupService.generarBackupYSubirAzure();

            File backupFile = resultado.getArchivoLocal();
            String urlAzure = resultado.getUrlAzure();

            backupAutomatizacionService.registrarAuditoria("MANUAL", "EXITO", backupFile.length(), null, urlAzure, idUsuario);
            FileSystemResource resource = new FileSystemResource(backupFile);
            HttpHeaders headers = new HttpHeaders();
            headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + backupFile.getName());
            headers.add("Cache-Control", "no-cache, no-store, must-revalidate");
            headers.add("Pragma", "no-cache");
            headers.add("Expires", "0");

            return ResponseEntity.ok()
                    .headers(headers)
                    .contentLength(backupFile.length())
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .body(resource);

        } catch (Exception e) {
            e.printStackTrace();
            backupAutomatizacionService.registrarAuditoria("MANUAL", "ERROR", 0L, e.getMessage(), idUsuario);
            return ResponseEntity.internalServerError().build();
        }
    }

    @GetMapping("/backup/descargar-nube")
    public ResponseEntity<Resource> descargarDesdeNube(@RequestParam String fileName, Authentication auth) {
        String nombre;
        try {
            nombre = java.net.URLDecoder.decode(fileName, java.nio.charset.StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
        if (!nombreValido(nombre)) return ResponseEntity.badRequest().build();
        try {
            Resource resource = backupService.descargarDeAzure(fileName);
            backupAutomatizacionService.registrarEnSiem("descargado de la nube", usuarioActual(auth));

            HttpHeaders headers = new HttpHeaders();
            headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + fileName);

            return ResponseEntity.ok()
                    .headers(headers)
                    .contentLength(resource.contentLength())
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .body(resource);

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().build();
        }
    }

    @PostMapping("/backup/restaurar/{idBackup}")
    public ResponseEntity<?> restaurarBackup(
            @PathVariable Long idBackup,
            @RequestParam(required = false, defaultValue = "clon") String modo, HttpServletRequest request) {

        String detalle = "Respaldo #" + idBackup + ", modo " + ("reemplazo".equalsIgnoreCase(modo) ? "reemplazo total" : "clon");
        try {
            if ("reemplazo".equalsIgnoreCase(modo)) {
                String mensaje = backupService.restaurarReemplazandoBdActual(idBackup);
                registrarRestauracion(request, detalle, true);
                return ResponseEntity.ok(Map.of("mensaje", mensaje, "modo", "reemplazo_total"));
            } else {
                String nombreNuevaBd = backupService.restaurarEnNuevaBd(idBackup);
                registrarRestauracion(request, detalle, true);
                return ResponseEntity.ok(Map.of(
                        "mensaje", "Restauración completada con éxito (Clon creado)",
                        "nombreNuevaBd", nombreNuevaBd,
                        "modo", "clon"
                ));
            }
        } catch (Exception e) {
            e.printStackTrace();
            registrarRestauracion(request, detalle, false);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error al restaurar: " + e.getMessage()));
        }
    }

    @GetMapping("/backup/configuracion")
    public ResponseEntity<ConfiguracionBackup> obtenerConfig() {
        return ResponseEntity.ok(backupAutomatizacionService.obtenerConfiguracion());
    }

    @PostMapping("/backup/configuracion")
    public ResponseEntity<ConfiguracionBackup> guardarConfig(@RequestBody ConfiguracionBackup config) {
        return ResponseEntity.ok(backupAutomatizacionService.guardarConfiguracion(config));
    }

    @GetMapping("/backup/historial")
    public ResponseEntity<List<HistorialBackup>> obtenerHistorial() {
        return ResponseEntity.ok(backupAutomatizacionService.obtenerHistorial());
    }

    @GetMapping("/backups-disponibles")
    public ResponseEntity<?> listarBackupsDeEmergencia() {
        try {
            return ResponseEntity.ok(backupService.listarBackupsDirectoDeAzure());
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("error", "Azure inaccesible: " + e.getMessage()));
        }
    }

    @PostMapping("/restaurar")
    public ResponseEntity<?> ejecutarResurreccion(@RequestBody Map<String, Object> payload, HttpServletRequest request) {

        System.out.println("👉 ¡LLEGÓ LA PETICIÓN DE RESTAURAR DESDE ANGULAR!");

        try {
            String zipFileName = String.valueOf(payload.get("nombreArchivo"));

            if (!nombreValido(zipFileName)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Debe enviar el nombreArchivo exacto"));
            }

            String mensaje = backupService.restaurarEmergenciaDesdeAzure(zipFileName);
            registrarRestauracion(request, "Recuperación de emergencia: " + zipFileName, true);

            System.out.println("✅ ¡RESTAURACIÓN FINALIZADA CON ÉXITO!");
            return ResponseEntity.ok(Map.of("mensaje", mensaje));

        } catch (Exception e) {
            System.err.println("❌ ERROR DENTRO DEL METODO RESTAURAR:");
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("error", "Fallo al restaurar: " + e.getMessage()));
        }
    }
}