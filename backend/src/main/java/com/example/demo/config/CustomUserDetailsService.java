package com.example.demo.config;

import com.example.demo.model.Usuario;
import com.example.demo.repository.UsuarioRepository;
import com.example.demo.service.SiemEventoService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final UsuarioRepository usuarioRepository;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Usuario usuario = usuarioRepository.findByCorreo(username)
                .orElseThrow(() -> new UsernameNotFoundException("Usuario no encontrado: " + username));

        String rol = usuario.getRol() != null ? usuario.getRol().getNombreRol() : "USER";

        List<SimpleGrantedAuthority> permisos = new ArrayList<>();
        permisos.add(new SimpleGrantedAuthority("ROLE_" + rol.toUpperCase()));
        // Módulos asignados al rol (roles.permisos_ui): USERS, REPORTES...
        if (usuario.getRol() != null && usuario.getRol().getPermisosUi() != null) {
            for (String p : usuario.getRol().getPermisosUi().split(",")) {
                if (!p.isBlank()) permisos.add(new SimpleGrantedAuthority("PERM_" + p.trim().toUpperCase()));
            }
        }

        return User.builder()
                .username(usuario.getCorreo())
                .password(usuario.getContrasena())
                .authorities(permisos)
                .disabled(SiemEventoService.cuentaSuspendida(usuario.getEstadoValidacion()))
                .build();
    }
}
