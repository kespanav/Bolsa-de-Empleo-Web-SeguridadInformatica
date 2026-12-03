CREATE TABLE IF NOT EXISTS seguridad.sistema_empresa (
    id_config INTEGER PRIMARY KEY DEFAULT 1,
    nombre_aplicativo VARCHAR(150) NOT NULL DEFAULT 'Bolsa de Empleo UTEQ',
    descripcion TEXT,
    logo_url TEXT,
    correo_soporte VARCHAR(150),
    telefono_contacto VARCHAR(20),
    direccion_institucion VARCHAR(255),
    fecha_creacion TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    fecha_actualizacion TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO seguridad.sistema_empresa (id_config, nombre_aplicativo, descripcion, correo_soporte)
VALUES (1, 'Bolsa de Empleo UTEQ', 'Sistema de gestion de ofertas y postulaciones laborales UTEQ', 'soporte@uteq.edu.ec')
ON CONFLICT (id_config) DO NOTHING;

CREATE OR REPLACE PROCEDURE seguridad.sp_actualizar_config_sistema(p_datos jsonb)
LANGUAGE plpgsql
AS $$
BEGIN
    UPDATE seguridad.sistema_empresa
    SET nombre_aplicativo = COALESCE(p_datos->>'nombre_aplicativo', nombre_aplicativo),
        descripcion = COALESCE(p_datos->>'descripcion', descripcion),
        correo_soporte = COALESCE(p_datos->>'correo_soporte', correo_soporte),
        telefono_contacto = COALESCE(p_datos->>'telefono_contacto', telefono_contacto),
        direccion_institucion = COALESCE(p_datos->>'direccion_institucion', direccion_institucion),
        fecha_actualizacion = CURRENT_TIMESTAMP
    WHERE id_config = 1;
END;
$$;

CREATE OR REPLACE PROCEDURE seguridad.sp_actualizar_logo_sistema(p_datos jsonb)
LANGUAGE plpgsql
AS $$
BEGIN
    UPDATE seguridad.sistema_empresa
    SET logo_url = COALESCE(p_datos->>'logo_url', logo_url),
        fecha_actualizacion = CURRENT_TIMESTAMP
    WHERE id_config = 1;
END;
$$;
