package com.example.demo;

import com.example.demo.service.AuthService;
import com.example.demo.service.JwtService;
import io.jsonwebtoken.ExpiredJwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Prueba unitaria del MÓDULO de autenticación y usuarios (backend, nivel módulo).
 * Cubre la gestión de códigos de verificación y tokens JWT.
 */
@ExtendWith(MockitoExtension.class)
class ModuloAutenticacionTest {

    private AuthService authService;
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        authService = new AuthService();
        jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secret", "miClaveSuperSecretaParaPruebasUnitariasDeJWT2026ConMasDe256BitsParaSeguridadTotal");
        ReflectionTestUtils.setField(jwtService, "expiration", 3600000L); // 1 hora
    }

    /**
     * T-AUT-01: Gestión de códigos de verificación (generación, validación, expiración y borrado).
     */
    @Test
    void gestionaLosCodigosDeVerificacion() throws Exception {
        String correo = "postulante.prueba@uteq.edu.ec";
        String codigoCorrecto = "123456";

        // 1. Guardar código y verificar código correcto
        authService.guardarCodigo(correo, codigoCorrecto);
        assertTrue(authService.validarCodigo(correo, codigoCorrecto), "El código correcto debe ser válido");

        // 2. Validar código incorrecto y correo inexistente
        assertFalse(authService.validarCodigo(correo, "999999"), "Un código erróneo debe retornar false");
        assertFalse(authService.validarCodigo("inexistente@uteq.edu.ec", codigoCorrecto), "Un correo no registrado debe retornar false");

        // 3. Simular expiración manipulando el campo interno 'expiracion' mediante Reflection
        Field codigosField = AuthService.class.getDeclaredField("codigos");
        codigosField.setAccessible(true);
        Map<?, ?> codigosMap = (Map<?, ?>) codigosField.get(authService);
        assertNotNull(codigoObj(authService, correo), "El objeto código debe existir en el mapa");

        Object codigoObj = codigoObj(authService, correo);
        Field expiracionField = codigoObj.getClass().getDeclaredField("expiracion");
        expiracionField.setAccessible(true);
        expiracionField.setLong(codigoObj, System.currentTimeMillis() - 1000L); // Forzar expirado

        assertFalse(authService.validarCodigo(correo, codigoCorrecto), "Un código expirado debe retornar false y autoeliminarse");
        assertNull(codigosMap.get(correo), "El código expirado debe haber sido eliminado del mapa interno");

        // 4. Borrado explícito
        authService.guardarCodigo(correo, "654321");
        authService.borrarCodigo(correo);
        assertFalse(authService.validarCodigo(correo, "654321"), "El código borrado explícitamente ya no debe existir");
    }

    private Object codigoObj(AuthService authService, String correo) throws Exception {
        Field codigosField = AuthService.class.getDeclaredField("codigos");
        codigosField.setAccessible(true);
        Map<?, ?> codigosMap = (Map<?, ?>) codigosField.get(authService);
        return codigosMap.get(correo);
    }

    /**
     * T-AUT-02: Generación de token JWT, extracción de claims, expiración y reenvío.
     */
    @Test
    void elTokenJwtYElReenvioDeCodigosSeComportanCorrectamente() {
        String email = "graduado@uteq.edu.ec";
        String rol = "Postulante";
        Long idSesion = 100L;

        // 1. Generación y extracción de Claims
        String token = jwtService.generarToken(email, rol, idSesion);
        assertNotNull(token, "El token JWT no debe ser nulo");
        assertEquals(email, jwtService.extractUsername(token), "El username del subject debe coincidir");
        assertEquals(idSesion, jwtService.extractIdSesion(token), "El ID de sesión en los claims debe coincidir");

        // 2. Validación de Token con UserDetails dueño vs intruso
        UserDetails dueno = new User(email, "password", Collections.emptyList());
        UserDetails intruso = new User("intruso@uteq.edu.ec", "password", Collections.emptyList());

        assertTrue(jwtService.isTokenValid(token, dueno), "El token debe ser válido para el usuario legítimo");
        assertFalse(jwtService.isTokenValid(token, intruso), "El token no debe ser válido para un usuario distinto");

        // 3. Token vencido
        ReflectionTestUtils.setField(jwtService, "expiration", -1000L); // Expirado en el pasado
        String tokenVencido = jwtService.generarToken(email, rol, idSesion);
        assertThrows(ExpiredJwtException.class, () -> jwtService.extractUsername(tokenVencido),
                "Un token con expiración en el pasado debe lanzar ExpiredJwtException");

        // 4. Reenvío de código: sobrescribe el código anterior
        authService.guardarCodigo(email, "111111");
        authService.guardarCodigo(email, "222222"); // Reenvío
        assertFalse(authService.validarCodigo(email, "111111"), "El código anterior debe quedar invalidado");
        assertTrue(authService.validarCodigo(email, "222222"), "El nuevo código reenviado debe ser el único válido");
    }
}
