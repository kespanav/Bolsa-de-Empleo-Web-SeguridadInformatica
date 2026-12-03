package com.example.demo.service.Impl;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CloudinaryService {

    private final Cloudinary cloudinary;

    @Value("${cloudinary.cloud-name:}")
    private String cloudName;

    @Value("${cloudinary.api-key:}")
    private String apiKey;

    @Value("${app.upload.base-url:http://localhost:8080}")
    private String baseUrl;

    public String subirImagenEArchivo(MultipartFile archivo) throws IOException {
        if (archivo == null || archivo.isEmpty()) {
            throw new IllegalArgumentException("El archivo a subir no puede estar vacío.");
        }

        // Si Cloudinary cuenta con credenciales configuradas, intenta usarlo primero
        if (cloudName != null && !cloudName.isBlank() && apiKey != null && !apiKey.isBlank()) {
            try {
                Map<?, ?> uploadResult = cloudinary.uploader().upload(
                        archivo.getBytes(),
                        ObjectUtils.asMap("resource_type", "auto")
                );
                Object secureUrl = uploadResult.get("secure_url");
                if (secureUrl != null) {
                    return secureUrl.toString();
                }
            } catch (Exception e) {
                System.err.println("⚠️ Cloudinary falló o no respondió: " + e.getMessage() + ". Utilizando almacenamiento local...");
            }
        }

        // Almacenamiento local (Modo local seguro sin dependencias externas)
        return guardarLocalmente(archivo);
    }

    private String guardarLocalmente(MultipartFile archivo) throws IOException {
        Path directorioDestino = Paths.get("uploads", "imagenes").toAbsolutePath().normalize();
        if (!Files.exists(directorioDestino)) {
            Files.createDirectories(directorioDestino);
        }

        String originalName = archivo.getOriginalFilename();
        String extension = "";
        if (originalName != null && originalName.contains(".")) {
            extension = originalName.substring(originalName.lastIndexOf(".")).toLowerCase();
        } else {
            extension = ".png";
        }

        String nombreArchivo = UUID.randomUUID().toString() + extension;
        Path rutaArchivo = directorioDestino.resolve(nombreArchivo);

        Files.copy(archivo.getInputStream(), rutaArchivo, StandardCopyOption.REPLACE_EXISTING);
        System.out.println("✅ Imagen guardada localmente en: " + rutaArchivo);

        return baseUrl + "/uploads/imagenes/" + nombreArchivo;
    }
}
