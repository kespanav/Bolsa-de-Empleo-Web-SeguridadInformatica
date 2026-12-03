package com.example.demo.controller;

import com.example.demo.dto.UsuarioEmpresaDTO;
import com.example.demo.repository.UsuarioImagenRepository;
import com.example.demo.service.IUsuarioEmpresaService;
import com.example.demo.service.Impl.CloudinaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/empresa-perfil")
@CrossOrigin(origins = "http://localhost:4200")
@RequiredArgsConstructor
public class PerfilEmpresaController {

    private final IUsuarioEmpresaService empresaService;
    private final CloudinaryService cloudinaryService;
    private final UsuarioImagenRepository usuarioImagenRepository;

    @PostMapping
    public ResponseEntity<UsuarioEmpresaDTO> guardar(@RequestBody UsuarioEmpresaDTO dto) {
        return ResponseEntity.ok(empresaService.guardar(dto));
    }

    @PutMapping("/{idEmpresa}")
    public ResponseEntity<?> editar(
            @PathVariable Long idEmpresa,
            @RequestBody UsuarioEmpresaDTO dto) {

        if (dto.getNombre() == null || dto.getNombre().trim().length() < 3 || dto.getNombre().trim().length() > 150) {
            return ResponseEntity.badRequest().body(Map.of("error", "El nombre de la empresa es obligatorio y debe tener entre 3 y 150 caracteres."));
        }
        if (!dto.getNombre().matches(".*[a-zA-ZáéíóúÁÉÍÓÚñÑ].*") || dto.getNombre().trim().matches("^\\d+$")) {
            return ResponseEntity.badRequest().body(Map.of("error", "El nombre de la empresa debe contener letras y no puede ser solo números."));
        }

        if (dto.getSitioWeb() != null && !dto.getSitioWeb().trim().isEmpty()) {
            if (!dto.getSitioWeb().trim().matches("^(https?://)?([a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,}(/.*)?$")) {
                return ResponseEntity.badRequest().body(Map.of("error", "El formato del sitio web es inválido (ej: www.miempresa.com o https://miempresa.com)."));
            }
        } else {
            return ResponseEntity.badRequest().body(Map.of("error", "El sitio web es obligatorio."));
        }

        if (dto.getDescripcion() == null || dto.getDescripcion().trim().length() < 15 || dto.getDescripcion().trim().length() > 1000) {
            return ResponseEntity.badRequest().body(Map.of("error", "La descripción de la empresa es obligatoria y debe tener al menos 15 caracteres."));
        }
        if (dto.getDescripcion().trim().matches("^\\d+$")) {
            return ResponseEntity.badRequest().body(Map.of("error", "La descripción de la empresa no puede ser solo numérica."));
        }

        return ResponseEntity.ok(empresaService.editar(idEmpresa, dto));
    }

    @GetMapping("/usuario/{idUsuario}")
    public ResponseEntity<UsuarioEmpresaDTO> obtenerPorUsuario(@PathVariable Long idUsuario) {
        return ResponseEntity.ok(empresaService.ObtenerIdUsuario(idUsuario));
    }
    @PostMapping("/{id}/logo")
    public ResponseEntity<?> actualizarLogoEmpresa(
            @PathVariable Long id,
            @RequestParam("archivo") MultipartFile archivo) {
        try {

            String urlSegura = cloudinaryService.subirImagenEArchivo(archivo);

            System.out.println("¡Éxito! La URL en Cloudinary es: " + urlSegura);
            usuarioImagenRepository.guardarUrlImagen(id.intValue(), urlSegura);
            return ResponseEntity.ok(Map.of("urlImagen", urlSegura));

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body("Error al subir la imagen a la nube");
        }
    }
}
