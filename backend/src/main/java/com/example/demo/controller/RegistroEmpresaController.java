package com.example.demo.controller;

import com.cloudinary.Cloudinary;
import com.example.demo.model.Ciudad;
import com.example.demo.model.Usuario;
import com.example.demo.repository.CiudadRepository;
import com.example.demo.service.IUsuarioService;
import com.example.demo.service.Impl.CloudinaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.dao.DataIntegrityViolationException;
import java.util.Map;

@RestController
@RequestMapping("/api/registro-empresa")
@CrossOrigin(origins = "http://localhost:4200")
@RequiredArgsConstructor
public class RegistroEmpresaController {

    private final IUsuarioService usuarioService;
    private  final CiudadRepository ciudadRepository;
    private BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @PostMapping("/crear")
    public ResponseEntity<?> registrarEmpresa(@RequestBody Map<String, Object> payload) {
        try {
            String correo = (String) payload.get("correo");
            String contrasena = (String) payload.get("contrasena");
            String nombreEmp = (String) payload.get("nombreEmpresa");
            String desc = (String) payload.get("descripcion");
            String web = (String) payload.get("sitioWeb");
            String ruc = (String) payload.get("ruc");

            if (correo == null || !correo.matches("^[\\w-\\.]+@([\\w-]+\\.)+[\\w-]{2,4}$")) {
                return ResponseEntity.badRequest().body(Map.of("error", "Ingrese un correo corporativo válido."));
            }

            if (contrasena == null || contrasena.trim().length() < 6) {
                return ResponseEntity.badRequest().body(Map.of("error", "La contraseña debe tener al menos 6 caracteres."));
            }

            if (nombreEmp == null || nombreEmp.trim().length() < 3 || nombreEmp.trim().length() > 150) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre de la empresa debe tener entre 3 y 150 caracteres."));
            }
            if (!nombreEmp.matches(".*[a-zA-ZáéíóúÁÉÍÓÚñÑ].*") || nombreEmp.trim().matches("^\\d+$")) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre de la empresa debe contener letras y no puede ser solo números."));
            }

            if (ruc == null || !ruc.trim().matches("^\\d{13}$")) {
                return ResponseEntity.badRequest().body(Map.of("error", "El RUC debe contener exactamente 13 dígitos numéricos."));
            }

            if (web != null && !web.trim().isEmpty() && !web.trim().matches("^(https?://)?([a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,}(/.*)?$")) {
                return ResponseEntity.badRequest().body(Map.of("error", "El formato del sitio web es inválido."));
            }

            if (payload.get("idCiudad") == null || payload.get("idCiudad").toString().trim().isEmpty() || "0".equals(payload.get("idCiudad").toString().trim())) {
                return ResponseEntity.badRequest().body(Map.of("error", "Debe seleccionar una provincia y ciudad válidas."));
            }

            Usuario usuario = new Usuario();
            usuario.setCorreo(correo.trim());
            usuario.setContrasena(encoder.encode(contrasena));
            usuario.setNombre(nombreEmp.trim());

            Integer idCiudad = Integer.valueOf(payload.get("idCiudad").toString());
            Ciudad ciudad = ciudadRepository.findById(idCiudad)
                    .orElseThrow(() -> new RuntimeException("Ciudad con ID " + idCiudad + " no encontrada"));
            usuario.setCiudad(ciudad);

            usuarioService.registrarEmpresaCompleta(usuario, nombreEmp.trim(), desc != null ? desc.trim() : "Empresa registrada", web != null ? web.trim() : "", ruc.trim());

            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(Map.of("mensaje", "¡Registro de empresa exitoso! Ahora puede iniciar sesión."));

        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "El correo o RUC ingresado ya se encuentra registrado."));

        }
        catch (Exception e) {
            // Captura de errores detallada para la UTEQ
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error en el registro de empresa: " + e.getMessage()));
        }

    }

}