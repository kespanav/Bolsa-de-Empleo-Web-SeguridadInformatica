package com.example.demo.controller;

import com.example.demo.dto.*;
import com.example.demo.repository.ExpLaboralRepository;
import com.example.demo.repository.UsuarioIdiomaRepository;
import com.example.demo.repository.UsuarioImagenRepository;
import com.example.demo.service.*;
import com.example.demo.service.Impl.CloudinaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.example.demo.repository.UsuarioRepository;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PerfilController {
    private final IPerfilProfesionalService iPerfilProfesionalService;
    private final CloudinaryService cloudinaryService;
    private final UsuarioImagenRepository usuarioImagenRepository;
    private final IExpLaboralService iExpLaboralService;
    private final ICursosServices iCursosServices;
    private final IUsuarioIdiomaService iUsuarioIdiomaService;
    private final IPerfilAcademicoService iPerfilAcademicoService;




    @GetMapping("/perfil/{idUsuario}")
    public ResponseEntity<?> obtenerPerfilCompleto(@PathVariable Long idUsuario) {
        try {
            PerfilProfesionalDTO perfil = iPerfilProfesionalService.obtenerPerfil(idUsuario);
            return ResponseEntity.ok(perfil);
        } catch (Exception e) {

            e.printStackTrace();
            return ResponseEntity.internalServerError().body("Error interno: " + e.getMessage());
        }
    }

    @PostMapping("/perfil-academico/registrar")
    public ResponseEntity<?> registrarAcademico(
            @RequestParam("idUsuario") Long idUsuario,
            @RequestParam("idCarrera") Integer idCarrera,
            @RequestParam("fechaGraduacion") String fechaGraduacion,
            @RequestParam(value = "numeroSenescyt", required = false) String registroSenescyt,
            @RequestParam(value = "archivo", required = false) MultipartFile archivo) {
        try {
            if (fechaGraduacion == null || fechaGraduacion.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "La fecha de graduación es obligatoria."));
            }
            LocalDate fGrad = LocalDate.parse(fechaGraduacion.trim());
            if (fGrad.isAfter(LocalDate.now())) {
                return ResponseEntity.badRequest().body(Map.of("error", "La fecha de graduación no puede ser una fecha futura."));
            }

            if (registroSenescyt != null && !registroSenescyt.trim().isEmpty()) {
                String reg = registroSenescyt.trim();
                if (reg.matches(".*[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ].*")) {
                    return ResponseEntity.badRequest().body(Map.of("error", "El registro SENESCYT no puede contener letras. Solo números y guiones."));
                }
                if (!reg.matches("^[0-9\\-]+$")) {
                    return ResponseEntity.badRequest().body(Map.of("error", "El registro SENESCYT solo permite números y guiones."));
                }
            }

            Map<String, Object> datos = new HashMap<>();
            datos.put("id_carrera", idCarrera);
            datos.put("fecha_graduacion", fechaGraduacion);
            datos.put("registro_senescyt", registroSenescyt);

            String advertencia = iPerfilProfesionalService.procesarYRegistrar(idUsuario, "academico", datos, archivo);
            return respuestaRegistro("Formación académica guardada", advertencia);
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("error", "Error al guardar formación: " + e.getMessage()));
        }
    }

    @PostMapping("/perfil-idioma/registrars")
    public ResponseEntity<?> registrarIdiomas(

            @RequestParam("idUsuario") Long idUsuario,
            @RequestParam("idIdioma") Integer idIdioma,
            @RequestParam("nivel") String nivel,
            @RequestParam(value = "codigoCertificado", required = false) String codigoCertificado,
            @RequestParam(value = "archivo", required = false) MultipartFile archivo) {

        try {
        Map<String, Object> datos = new HashMap<>();
        datos.put("id_idioma", idIdioma);
        datos.put("nivel", nivel);
        datos.put("codigo_certificado", codigoCertificado);

        String advertencia = iPerfilProfesionalService.procesarYRegistrar(idUsuario, "idioma", datos, archivo);
        return respuestaRegistro("Idioma guardado exitosamente", advertencia);
        }
        catch (Exception e){
            e.printStackTrace();
            return ResponseEntity.internalServerError().body("Error a guardar idiomas");

        }

    }

    @PostMapping("/exp-laboral/registrar")
    public ResponseEntity<?> registrarExperiencia(
            @RequestParam("idUsuario") Long idUsuario,
            @RequestParam("cargosIds") List<Integer> cargosIds,
            @RequestParam("idEmpresaCatalogo") Integer idEmpresaCatalogo,
            @RequestParam("fechaInicio") String fechaInicio,
            @RequestParam(value = "fechaFin", required = false) String fechaFin,
            @RequestParam(value = "descripcion", required = false, defaultValue = "") String descripcion,
            @RequestParam("idCiudad") Integer idCiudad,
            @RequestParam(value = "archivo", required = false) MultipartFile archivo) {
        try {
            if (cargosIds == null || cargosIds.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Debe incluir al menos un cargo."));
            }

            if (fechaInicio == null || fechaInicio.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "La fecha de inicio es obligatoria."));
            }
            LocalDate fIni = LocalDate.parse(fechaInicio.trim());
            if (fIni.isAfter(LocalDate.now())) {
                return ResponseEntity.badRequest().body(Map.of("error", "La fecha de inicio no puede ser una fecha futura."));
            }
            if (fechaFin != null && !fechaFin.trim().isEmpty()) {
                LocalDate fFin = LocalDate.parse(fechaFin.trim());
                if (fFin.isAfter(LocalDate.now())) {
                    return ResponseEntity.badRequest().body(Map.of("error", "La fecha de fin no puede ser una fecha futura."));
                }
                if (fIni.isAfter(fFin)) {
                    return ResponseEntity.badRequest().body(Map.of("error", "La fecha de inicio no puede ser posterior a la fecha de fin."));
                }
            }

            Map<String, Object> datos = new HashMap<>();
            datos.put("cargos_ids", cargosIds);
            datos.put("id_empresa_catalogo", idEmpresaCatalogo);
            datos.put("fecha_inicio", fechaInicio);
            datos.put("fecha_fin", fechaFin);
            datos.put("descripcion", descripcion != null ? descripcion : "");
            datos.put("id_ciudad", idCiudad);

            String advertencia = iPerfilProfesionalService.procesarYRegistrar(idUsuario, "experiencia", datos, archivo);
            return respuestaRegistro("Experiencia laboral guardada", advertencia);
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("error", "Error al guardar experiencia: " + e.getMessage()));
        }
    }

    @PostMapping("/perfil-curso/registrar")
    public ResponseEntity<?> registrarCurso(
            @RequestParam("idUsuario") Long idUsuario,
            @RequestParam("nombreCurso") String nombreCurso,
            @RequestParam("institucion") String institucion,
            @RequestParam(value = "horasDuracion", required = false) Integer horasDuracion,
            @RequestParam(value = "archivo", required = false) MultipartFile archivo) {
        try {
            if (nombreCurso == null || nombreCurso.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre del curso es obligatorio."));
            }
            nombreCurso = nombreCurso.trim();
            if (nombreCurso.matches("^\\d+$") || !nombreCurso.matches(".*[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ].*")) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre del curso debe contener letras, no puede ser solo números."));
            }

            if (institucion == null || institucion.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre de la institución es obligatorio."));
            }
            institucion = institucion.trim();
            if (institucion.matches("^\\d+$") || !institucion.matches(".*[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ].*")) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre de la institución debe contener letras, no puede ser solo números."));
            }

            if (horasDuracion != null && horasDuracion <= 0) {
                return ResponseEntity.badRequest().body(Map.of("error", "Las horas de duración deben ser mayores a cero."));
            }

            Map<String, Object> datos = new HashMap<>();
            datos.put("nombre_curso", nombreCurso);
            datos.put("institucion", institucion);
            datos.put("horas_duracion", horasDuracion);

            String advertencia = iPerfilProfesionalService.procesarYRegistrar(idUsuario, "curso", datos, archivo);
            return respuestaRegistro("Curso guardado exitosamente", advertencia);
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("error", "Error al guardar curso: " + e.getMessage()));
        }
    }

    private ResponseEntity<Map<String, String>> respuestaRegistro(String mensaje, String advertencia) {
        Map<String, String> body = new HashMap<>();
        body.put("mensaje", mensaje);
        if (advertencia != null && !advertencia.isBlank()) {
            body.put("advertencia", advertencia);
        }
        return ResponseEntity.ok(body);
    }

    @PostMapping("/perfil/{id}/foto")
    public ResponseEntity<?> actualizarLogoUsuario(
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

    @DeleteMapping("/perfil/{idUsuario}/item/{tipoItem}/{idItem}")
    public ResponseEntity<?> eliminarItemPerfil(
            @PathVariable Long idUsuario,
            @PathVariable String tipoItem,
            @PathVariable Integer idItem) {
        try {

            iPerfilProfesionalService.eliminarItem(idUsuario, tipoItem, idItem);
            return ResponseEntity.ok(Map.of("mensaje", "elemento eliminado exitosamente"));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body("error al eliminar el elemento");
        }
    }


    @PostMapping("/perfil/cargos/crear")
    public ResponseEntity<?> crearNuevoCargo(@RequestBody Map<String, Object> payload) {
        try {
            String nombreCargo = (String) payload.get("nombreCargo");
            if (nombreCargo == null || nombreCargo.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre del cargo no puede estar vacío."));
            }
            nombreCargo = nombreCargo.trim();
            if (nombreCargo.matches("^\\d+$") || !nombreCargo.matches(".*[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ].*")) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre del cargo debe contener letras, no puede ser únicamente numérico."));
            }

            Integer nuevoId = iPerfilProfesionalService.RegistrarCargo(nombreCargo);

            return ResponseEntity.ok(Map.of(
                    "idCargo", nuevoId,
                    "nombreCargo", nombreCargo
            ));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body("error interno del servidor");
        }
    }

    @PostMapping("/perfil/empresas/crear")
    public ResponseEntity<?> crearNuevaEmpresa(@RequestBody Map<String, Object> payload) {
        try {
            String nombre = (String) payload.get("nombre_empresa");
            if (nombre == null || nombre.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre de la empresa es obligatorio."));
            }
            nombre = nombre.trim();
            if (!nombre.matches(".*[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ].*")) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre de la empresa debe contener letras."));
            }

            String ruc = (String) payload.get("ruc");
            if (ruc != null && !ruc.trim().isEmpty()) {
                ruc = ruc.trim();
                if (!ruc.matches("^[0-9]{13}$")) {
                    return ResponseEntity.badRequest().body(Map.of("error", "El RUC debe contener exactamente 13 dígitos numéricos."));
                }
            } else {
                ruc = null;
            }

            Integer idCat = payload.get("id_categoria") != null ?
                    Integer.valueOf(payload.get("id_categoria").toString()) : null;

            Integer nuevoId = iPerfilProfesionalService.RegistrarCatalogoEmpresa(nombre, ruc, idCat);

            return ResponseEntity.ok(Map.of(
                    "idEmpresaCatalogo", nuevoId,
                    "nombreEmpresa", nombre
            ));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body("error al procesar la empresa");
        }
    }
    @PutMapping("/perfil/{idUsuario}/actualizar-personales")
    public ResponseEntity<?> actualizarDatosPersonales(
            @PathVariable Long idUsuario,
            @RequestBody ActualizarPerfilDTO dto) {
        try {
            String nombreCompleto = dto.getNombreCompleto() != null ? dto.getNombreCompleto().trim() : "";
            if (nombreCompleto.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre completo es obligatorio."));
            }

            if (nombreCompleto.matches(".*\\d.*")) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre no puede contener números. Solo se permiten letras."));
            }

            if (!nombreCompleto.matches("^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]+$")) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre solo debe contener letras y espacios, sin caracteres especiales."));
            }

            if (dto.getTelefono() != null && !dto.getTelefono().trim().isEmpty()) {
                String tel = dto.getTelefono().trim();
                if (tel.matches(".*[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ].*")) {
                    return ResponseEntity.badRequest().body(Map.of("error", "El teléfono no puede contener letras. Solo números."));
                }
                if (!tel.matches("^[0-9]{9,15}$")) {
                    return ResponseEntity.badRequest().body(Map.of("error", "El teléfono debe contener solo números (9 a 15 dígitos)."));
                }
            }

            if (dto.getFechaNacimiento() != null && !dto.getFechaNacimiento().trim().isEmpty()) {
                LocalDate fn = LocalDate.parse(dto.getFechaNacimiento().trim());
                if (fn.isAfter(LocalDate.now())) {
                    return ResponseEntity.badRequest().body(Map.of("error", "La fecha de nacimiento no puede ser futura."));
                }
                if (fn.isAfter(LocalDate.now().minusYears(18))) {
                    return ResponseEntity.badRequest().body(Map.of("error", "Debes ser mayor de 18 años para actualizar tu perfil."));
                }
            }

            if (dto.getIdCiudad() == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "Debe seleccionar una ciudad válida."));
            }

            String[] partes = nombreCompleto.split(" ", 2);
            String nombre = partes[0];
            String apellido = partes.length > 1 ? partes[1] : "";

            iPerfilProfesionalService.actualizarDatosPersonales(
                    idUsuario,
                    nombre,
                    apellido,
                    dto.getFechaNacimiento(),
                    dto.getGenero(),
                    dto.getTelefono(),
                    dto.getIdCiudad()
            );

            return ResponseEntity.ok(Map.of("mensaje", "datos personales actualizados exitosamente"));

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("error", "error al actualizar los datos personales"));
        }
    }

    @PostMapping("/perfil/exp-laboral/actualizar")
    public ResponseEntity<?> actualizarExperiencia(@ModelAttribute ActualizarExperienciaLaboralDTO dto) {
        try {
            if (dto.getIdExpLaboral() == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "El ID de la experiencia es obligatorio para actualizar."));
            }
            if (dto.getCargosIds() == null || dto.getCargosIds().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Debe incluir al menos un cargo."));
            }
            if (dto.getIdEmpresaCatalogo() == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "Debe seleccionar una empresa."));
            }
            if (dto.getIdCiudad() == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "Debe seleccionar una ciudad."));
            }
            if (dto.getFechaInicio() == null || dto.getFechaInicio().trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "La fecha de inicio es obligatoria."));
            }
            LocalDate fIni = LocalDate.parse(dto.getFechaInicio().trim());
            if (fIni.isAfter(LocalDate.now())) {
                return ResponseEntity.badRequest().body(Map.of("error", "La fecha de inicio no puede ser una fecha futura."));
            }
            if (dto.getFechaFin() != null && !dto.getFechaFin().trim().isEmpty()) {
                LocalDate fFin = LocalDate.parse(dto.getFechaFin().trim());
                if (fFin.isAfter(LocalDate.now())) {
                    return ResponseEntity.badRequest().body(Map.of("error", "La fecha de fin no puede ser una fecha futura."));
                }
                if (fIni.isAfter(fFin)) {
                    return ResponseEntity.badRequest().body(Map.of("error", "La fecha de inicio no puede ser posterior a la fecha de fin."));
                }
            }
            iExpLaboralService.actualizarExpLaboral(dto);
            return ResponseEntity.ok(Map.of("mensaje", "Experiencia laboral actualizada con éxito"));

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("error", "Error al actualizar la experiencia: " + e.getMessage()));
        }
    }
@PostMapping("/perfil/modificar-cursos/actualizar")
     public  ResponseEntity <?> actualizarCursos(@ModelAttribute ActualizarCursosDTO dto){
        try{
            if (dto.getIdCurso()==null)
            {
                return   ResponseEntity.badRequest().body(Map.of("error","No se pudo encontrar el ID del Curso"));
            }
            if (dto.getNombreCurso() == null || dto.getNombreCurso().trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre del curso es obligatorio."));
            }
            String nombreC = dto.getNombreCurso().trim();
            if (nombreC.matches("^\\d+$") || !nombreC.matches(".*[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ].*")) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre del curso debe contener letras, no solo números."));
            }

            if (dto.getInstitucion() == null || dto.getInstitucion().trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "El nombre de la institución es obligatorio."));
            }
            String inst = dto.getInstitucion().trim();
            if (inst.matches("^\\d+$") || !inst.matches(".*[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ].*")) {
                return ResponseEntity.badRequest().body(Map.of("error", "La institución debe contener letras, no solo números."));
            }

            if (dto.getHorasDuracion() != null && dto.getHorasDuracion() <= 0) {
                return ResponseEntity.badRequest().body(Map.of("error", "Las horas de duración deben ser mayores a cero."));
            }

            iCursosServices.modificarCursos(dto);
            return  ResponseEntity.ok(Map.of("mensaje","Curso Registrado correctamente"));

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("error", "Error al actualizar el curso: " + e.getMessage()));
        }
     }

    @PostMapping("/perfil/academico/actualizar")
    public ResponseEntity<?> actualizarAcademico(@ModelAttribute ActualizarAcademicoDTO dto) {
        try {
            if (dto.getIdAcademico() == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "El ID del título es obligatorio"));
            }
            if (dto.getFechaGraduacion() != null && !dto.getFechaGraduacion().trim().isEmpty()) {
                LocalDate fGrad = LocalDate.parse(dto.getFechaGraduacion().trim());
                if (fGrad.isAfter(LocalDate.now())) {
                    return ResponseEntity.badRequest().body(Map.of("error", "La fecha de graduación no puede ser una fecha futura."));
                }
            }
            if (dto.getNumeroSenescyt() != null && !dto.getNumeroSenescyt().trim().isEmpty()) {
                String reg = dto.getNumeroSenescyt().trim();
                if (reg.matches(".*[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ].*")) {
                    return ResponseEntity.badRequest().body(Map.of("error", "El registro SENESCYT no puede contener letras. Solo números y guiones."));
                }
                if (!reg.matches("^[0-9\\-]+$")) {
                    return ResponseEntity.badRequest().body(Map.of("error", "El registro SENESCYT solo permite números y guiones."));
                }
            }
            iPerfilAcademicoService.actualizarAcademico(dto);
            return ResponseEntity.ok(Map.of("mensaje", "Título académico actualizado correctamente"));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("error", "Error al actualizar título: " + e.getMessage()));
        }
    }

    @PostMapping("/perfil/idioma/actualizar")
    public ResponseEntity<?> actualizarIdioma(@ModelAttribute ActualizarIdiomaDTO dto) {
        try {
            if (dto.getIdUsuarioIdioma() == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "El ID del idioma es obligatorio"));
            }
            iUsuarioIdiomaService.actualizarIdioma(dto);
            return ResponseEntity.ok(Map.of("mensaje", "Idioma actualizado correctamente"));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().body(Map.of("error", "Error al actualizar idioma: " + e.getMessage()));
        }
    }
}
