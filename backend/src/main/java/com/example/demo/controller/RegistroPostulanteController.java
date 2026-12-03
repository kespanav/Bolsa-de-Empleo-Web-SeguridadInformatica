package com.example.demo.controller;

import com.example.demo.model.Ciudad;
import com.example.demo.model.Usuario;
import com.example.demo.repository.CiudadRepository;
import com.example.demo.service.AuthService;
import com.example.demo.service.IUsuarioService; // Cambiado a la Interfaz
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import com.example.demo.repository.UsuarioRepository;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/registro-postulante")
@CrossOrigin(origins = "http://localhost:4200")
@RequiredArgsConstructor
public class RegistroPostulanteController {


    private final  IUsuarioService usuarioService;

    private final AuthService authService;
    private final CiudadRepository ciudadRepository;

    private BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @Value("${registro.permitir-omitir-verificacion:false}")
    private boolean permitirOmitirVerificacion;

    @PostMapping("/crear")
    public ResponseEntity<?> registrarPostulante(@RequestBody Map<String, Object> payload) {
        try {
            // 1. EXTRAER DATOS BÁSICOS DEL PAYLOAD (PascalCase como en tu Angular)
            String correo = (String) payload.get("Correo");
            String codigoIngresado = (String) payload.get("codigoIngresado");
            boolean omitirVerificacion = permitirOmitirVerificacion
                    && esVerdadero(payload.get("omitirVerificacionCorreo"));
            if (correo == null || !correo.matches("^[\\w-\\.]+@([\\w-]+\\.)+[\\w-]{2,4}$")) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "Ingrese un correo electrónico válido."));
            }

            if (!omitirVerificacion) {
                boolean esValido = authService.validarCodigo(correo, codigoIngresado);
                if (!esValido) {
                    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                            .body(Map.of("error", "El código de verificación es incorrecto o ya expiró."));
                }
            }

            // 2. VALIDACIONES DE INTEGRIDAD
            String nombre = (String) payload.get("Nombre");
            if (nombre == null || nombre.trim().isEmpty()) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "El nombre es obligatorio."));
            }
            nombre = nombre.trim();
            if (nombre.matches(".*\\d.*") || !nombre.matches("^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]+$")) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "El nombre solo debe contener letras, sin números ni caracteres especiales."));
            }

            String apellido = (String) payload.get("Apellido");
            if (apellido == null || apellido.trim().isEmpty()) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "El apellido es obligatorio."));
            }
            apellido = apellido.trim();
            if (apellido.matches(".*\\d.*") || !apellido.matches("^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]+$")) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "El apellido solo debe contener letras, sin números ni caracteres especiales."));
            }

            String passRaw = (String) payload.get("Contrasena");
            if (passRaw == null || passRaw.trim().length() < 6) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "La contraseña debe tener al menos 6 caracteres."));
            }

            String telefono = (String) payload.get("Telefono");
            if (telefono != null && !telefono.trim().isEmpty()) {
                telefono = telefono.trim();
                if (telefono.matches(".*[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ].*")) {
                    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                            .body(Map.of("error", "El teléfono no puede contener letras. Solo números."));
                }
                if (!telefono.matches("^[0-9]{9,15}$")) {
                    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                            .body(Map.of("error", "El teléfono debe contener entre 9 y 15 dígitos numéricos."));
                }
            }

            if (payload.get("FechaNacimiento") == null || payload.get("FechaNacimiento").toString().trim().isEmpty()) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "La fecha de nacimiento es obligatoria."));
            }

            LocalDate fechaNac = LocalDate.parse(payload.get("FechaNacimiento").toString().trim());
            if (fechaNac.isAfter(LocalDate.now())) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "La fecha de nacimiento no puede ser futura."));
            }
            if (fechaNac.isAfter(LocalDate.now().minusYears(18))) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "Debes ser mayor de 18 años para registrarte."));
            }

            if (payload.get("idCiudad") == null || payload.get("idCiudad").toString().trim().isEmpty() || "0".equals(payload.get("idCiudad").toString().trim())) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "Debe seleccionar una provincia y ciudad válidas."));
            }

            // 3. MAPEO HACIA LA ENTIDAD USUARIO
            Usuario postulante = new Usuario();
            postulante.setNombre(nombre);
            postulante.setApellido(apellido);
            postulante.setTelefono(telefono);
            postulante.setCorreo(correo.trim());
            postulante.setGenero((String) payload.get("Genero"));
            postulante.setContrasena(encoder.encode(passRaw));
            postulante.setFechaNacimiento(fechaNac);

            // 4. VINCULACIÓN DE CIUDAD (Integridad Referencial)
            Integer idCiudad = Integer.valueOf(payload.get("idCiudad").toString());
            Ciudad ciudad = ciudadRepository.findById(idCiudad)
                    .orElseThrow(() -> new RuntimeException("La Ciudad con ID " + idCiudad + " no existe en la BD."));
            postulante.setCiudad(ciudad);

            // 5. EJECUCIÓN DEL PROCEDIMIENTO ALMACENADO
            usuarioService.registrarUsuarioNormal(postulante);

            if (!omitirVerificacion) {
                authService.borrarCodigo(correo);
            }

            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(Map.of("mensaje", "¡Registro completado con éxito! Bienvenido a la Bolsa de Empleo."));

        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "El correo ingresado ya se encuentra registrado en el sistema."));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error interno en el servidor: " + e.getMessage()));
        }
    }

    private boolean esVerdadero(Object valor) {
        if (valor == null) {
            return false;
        }
        if (valor instanceof Boolean bool) {
            return bool;
        }
        return "true".equalsIgnoreCase(valor.toString().trim());
    }

    private final UsuarioRepository usuarioRepository;
    @PutMapping("/actualizar/{id}")
    public ResponseEntity<?> actualizarPostulante(
            @PathVariable("id") Long id,            // Identificador del usuario a modificar
            @RequestBody Map<String, Object> payload, // Datos enviados desde Angular
            HttpServletRequest request,               // Requerimiento: Captura objeto request
            HttpSession session                       // Requerimiento: Gestión de session
    ) {
        try {
            // 1. GESTIÓN DE ÁMBITO (Request): Capturamos metadatos de la petición
            String ipOrigen = request.getRemoteAddr();
            System.out.println("Intento de actualización desde IP: " + ipOrigen);

            // 2. Buscar usuario existente
            Usuario postulante = usuarioRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Usuario no encontrado con ID: " + id));

            // 3. Actualización selectiva (Solo lo que venga en el payload)
            if (payload.containsKey("Nombre")) {
                String n = (String) payload.get("Nombre");
                if (n != null && !n.trim().isEmpty()) {
                    n = n.trim();
                    if (n.matches(".*\\d.*") || !n.matches("^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]+$")) {
                        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                                .body(Map.of("error", "El nombre solo debe contener letras, sin números."));
                    }
                    postulante.setNombre(n);
                }
            }

            if (payload.containsKey("Apellido")) {
                String a = (String) payload.get("Apellido");
                if (a != null && !a.trim().isEmpty()) {
                    a = a.trim();
                    if (a.matches(".*\\d.*") || !a.matches("^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]+$")) {
                        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                                .body(Map.of("error", "El apellido solo debe contener letras, sin números."));
                    }
                    postulante.setApellido(a);
                }
            }

            if (payload.containsKey("Telefono")) {
                String t = (String) payload.get("Telefono");
                if (t != null && !t.trim().isEmpty()) {
                    t = t.trim();
                    if (t.matches(".*[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ].*") || !t.matches("^[0-9]{9,15}$")) {
                        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                                .body(Map.of("error", "El teléfono solo debe contener números."));
                    }
                    postulante.setTelefono(t);
                }
            }

            // Manejo de la contraseña (si se desea cambiar)
            if (payload.get("Contrasena") != null && !((String) payload.get("Contrasena")).isEmpty()) {
                postulante.setContrasena(encoder.encode((String) payload.get("Contrasena")));
            }

            // 4. Actualización de Ciudad
            if (payload.get("idCiudad") != null) {
                Integer idCiudad = Integer.valueOf(payload.get("idCiudad").toString());
                Ciudad ciudad = ciudadRepository.findById(idCiudad)
                        .orElseThrow(() -> new RuntimeException("Ciudad no válida"));
                postulante.setCiudad(ciudad);
            }

            // 5. Persistencia: JPA detecta el ID y ejecuta un UPDATE automáticamente
            usuarioService.registrarUsuarioNormal(postulante); // Reutilizamos el service que ya tienes

            // 6. GESTIÓN DE ÁMBITO (Session): Recuperar quién realizó el cambio
            String editor = (String) session.getAttribute("nombre_usuario");
            System.out.println("Cambio guardado por el usuario en sesión: " + editor);

            return ResponseEntity.ok(Map.of(
                    "mensaje", "Perfil actualizado con éxito",
                    "editor_sesion", editor != null ? editor : "Sistema"
            ));

        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error al actualizar: " + e.getMessage()));
        }
    }
}