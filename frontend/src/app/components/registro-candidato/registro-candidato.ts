import { Component, OnInit, ChangeDetectorRef } from '@angular/core'; // 🔥 1. Agregado ChangeDetectorRef
import { CommonModule } from '@angular/common';
import { ReactiveFormsModule, FormBuilder, FormGroup, Validators, FormsModule } from '@angular/forms';
import { HttpClient, HttpClientModule } from '@angular/common/http';
import { RouterLink, Router } from '@angular/router';
import { UiNotificationService } from '../../services/ui-notification.service';
import { API_BASE_URL } from '../../config/api-base';

import { SocialAuthService, GoogleSigninButtonModule } from '@abacritt/angularx-social-login';

@Component({
  selector: 'app-registro-candidato',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, FormsModule, RouterLink, HttpClientModule, GoogleSigninButtonModule],
  templateUrl: './registro-candidato.html',
  styleUrl: './registro-candidato.css'
})
export class RegistroCandidatoComponent implements OnInit {

  enviandoCodigo: boolean = false;
  codigoValido: boolean = false;
  codigoInvalido: boolean = false;
  correoVerificado: boolean = false;
  verificacionCorreoObligatoria = true;
  fechaMaxima: string = '';
  fechaMinima: string = '';
  registrando: boolean = false;
  provincias: any[] = [];
  ciudades: any[] = [];


  nombre: string = '';
  apellido: string = '';
  correo: string = '';
  codigoVerificacion: string = '';
  contrasena: string = '';
  telefono: string = '';
  genero: string = '';
  fechaNac: string = '';
  idProvinciaSeleccionada: number | null = null;
  idCiudadSeleccionada: number | null = null;

  constructor(
    private http: HttpClient,
    private router: Router,
    private ui: UiNotificationService,
    private authService: SocialAuthService,
    private cdr: ChangeDetectorRef
  ) {}

  ngOnInit() {
    this.cargarProvincias();
    this.configurarFechaMaxima();

    this.authService.authState.subscribe((user) => {
      if (user) {
        this.ui.info('Verificando cuenta con el servidor...');

        this.http.post<any>(`${API_BASE_URL}/auth/email/google`, {
          token: user.idToken
        }).subscribe({
          next: (res) => {
            if (res.status === 'success') {
              localStorage.setItem('token', res.token_sistema);
              localStorage.setItem('user', JSON.stringify(res.user));

              localStorage.setItem('idUsuario', res.user.idUsuario || res.user.id_usuario);
              localStorage.setItem('rol', res.user.rol || 'POSTULANTE');

              this.ui.exito(`¡Bienvenido, ${res.user.nombre}!`);

              setTimeout(() => {
                this.router.navigate(['/menu-principal/dashboard-postulante']);
              }, 1500);
            }
          },
          error: (err) => {
            console.error('Error en el login:', err);
            this.ui.error('Error al sincronizar con el servidor. Intenta de nuevo.');
          }
        });
      }
    });
  }
  configurarFechaMaxima() {
    const hoy = new Date();
    const hace18Anios = new Date(hoy.getFullYear() - 18, hoy.getMonth(), hoy.getDate());
    this.fechaMaxima = hace18Anios.toISOString().split('T')[0];

    const hace70Anios = new Date(hoy.getFullYear() - 70, hoy.getMonth(), hoy.getDate());
    this.fechaMinima = hace70Anios.toISOString().split('T')[0];
  }

  esMayorDeEdad(fecha: string): boolean {
    if (!fecha) return false;
    const nacimiento = new Date(fecha);
    const hoy = new Date();
    let edad = hoy.getFullYear() - nacimiento.getFullYear();
    const mes = hoy.getMonth() - nacimiento.getMonth();

    if (mes < 0 || (mes === 0 && hoy.getDate() < nacimiento.getDate())) {
      edad--;
    }
    return edad >= 18;
  }

  cargarProvincias() {
    this.http.get<any[]>(`${API_BASE_URL}/ubicaciones/provincias`)
      .subscribe({
        next: (data) => {
          this.provincias = data;
        },
        error: (err) => console.error('Error al cargar provincias', err)
      });
  }

  onProvinciaChange() {
    if (this.idProvinciaSeleccionada) {
      this.http.get<any[]>(`${API_BASE_URL}/ubicaciones/ciudades/${this.idProvinciaSeleccionada}`)
        .subscribe({
          next: (data) => {
            this.ciudades = data;
            this.idCiudadSeleccionada = null;
          },
          error: (err) => console.error('Error al cargar ciudades', err)
        });
    }
  }

  onToggleVerificacionCorreo() {
    if (!this.verificacionCorreoObligatoria) {
      this.codigoVerificacion = '';
      this.codigoValido = false;
      this.codigoInvalido = false;
    } else {
      this.correoVerificado = false;
    }
  }

  get botonRegistrarDeshabilitado(): boolean {
    if (this.registrando) {
      return true;
    }
    return this.verificacionCorreoObligatoria && !this.correoVerificado;
  }

  enviarCodigo() {
    if (!this.verificacionCorreoObligatoria) {
      return;
    }
    if (!this.correo) {
      this.ui.advertencia('Por favor, ingresa un correo válido');
      return;
    }
    this.enviandoCodigo = true;
    this.http.post(`${API_BASE_URL}/auth/enviar-codigo`, {Correo: this.correo})
      .subscribe({
        next: () => {
          this.enviandoCodigo = false;
          this.ui.info('Código enviado con éxito');
        },
        error: () => {
          this.enviandoCodigo = false;
          this.ui.error('Error al enviar el código');
        }
      });
  }

  validarCodigoVisual() {
    if (!this.verificacionCorreoObligatoria) {
      return;
    }
    if (this.codigoVerificacion.length === 6) {
      this.codigoValido = true;
      this.codigoInvalido = false;
      this.correoVerificado = true;
    } else {
      this.codigoValido = false;
      this.correoVerificado = false;
    }
  }

  tieneNumeros(texto: string): boolean {
    return /\d/.test(texto || '');
  }

  esSoloLetras(texto: string): boolean {
    if (!texto || !texto.trim()) return false;
    return /^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\s]+$/.test(texto.trim());
  }

  tieneLetras(texto: string): boolean {
    return /[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ]/.test(texto || '');
  }

  esTelefonoValido(tel: string): boolean {
    if (!tel || !tel.trim()) return true;
    return /^[0-9]{10}$/.test(tel.trim());
  }

  esCorreoValido(): boolean {
    if (!this.correo) return false;
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(this.correo.trim());
  }

  esContrasenaValida(): boolean {
    if (!this.contrasena) return false;
    return this.contrasena.length >= 8;
  }

  registrar() {
    if (!this.nombre || !this.nombre.trim()) {
      this.ui.advertencia('⚠️ El nombre es obligatorio.');
      return;
    }

    if (this.tieneNumeros(this.nombre)) {
      this.ui.error('⚠️ El nombre no puede contener números. Solo letras.');
      return;
    }

    if (!this.esSoloLetras(this.nombre)) {
      this.ui.error('⚠️ El nombre solo debe contener letras y espacios.');
      return;
    }

    if (!this.apellido || !this.apellido.trim()) {
      this.ui.advertencia('⚠️ El apellido es obligatorio.');
      return;
    }

    if (this.tieneNumeros(this.apellido)) {
      this.ui.error('⚠️ El apellido no puede contener números. Solo letras.');
      return;
    }

    if (!this.esSoloLetras(this.apellido)) {
      this.ui.error('⚠️ El apellido solo debe contener letras y espacios.');
      return;
    }

    if (!this.esCorreoValido()) {
      this.ui.advertencia('⚠️ Ingrese un correo electrónico válido.');
      return;
    }

    if (this.verificacionCorreoObligatoria && !this.correoVerificado) {
      this.ui.advertencia('Debes verificar tu correo antes de registrarte.');
      return;
    }

    if (!this.esContrasenaValida()) {
      this.ui.advertencia('⚠️ La contraseña debe tener al menos 8 caracteres.');
      return;
    }

    if (this.telefono && this.tieneLetras(this.telefono)) {
      this.ui.error('⚠️ El teléfono no puede contener letras. Solo números.');
      return;
    }

    if (this.telefono && !this.esTelefonoValido(this.telefono)) {
      this.ui.error('⚠️ El teléfono debe contener exactamente 10 dígitos numéricos.');
      return;
    }

    if (!this.genero) {
      this.ui.advertencia('⚠️ Debe seleccionar el género.');
      return;
    }

    if (!this.idProvinciaSeleccionada || !this.idCiudadSeleccionada) {
      this.ui.advertencia('⚠️ Por favor, selecciona tu ubicación (Provincia y Ciudad).');
      return;
    }

    if (!this.fechaNac || !this.esMayorDeEdad(this.fechaNac)) {
      this.ui.error('Debes ser mayor de 18 años para registrarte en la plataforma.');
      return;
    }
    this.registrando = true;
    const payload = {
      Nombre: this.nombre,
      Apellido: this.apellido,
      Telefono: this.telefono,
      Correo: this.correo,
      Contrasena: this.contrasena,
      Genero: this.genero,
      FechaNacimiento: this.fechaNac,
      idCiudad: this.idCiudadSeleccionada,
      codigoIngresado: this.verificacionCorreoObligatoria ? this.codigoVerificacion : '',
      omitirVerificacionCorreo: !this.verificacionCorreoObligatoria
    };

    this.http.post(`${API_BASE_URL}/registro-postulante/crear`, payload)
      .subscribe({
        next: (res) => {
          this.ui.exito('¡Postulante registrado con éxito!');
          this.router.navigate(['/api/auth/login']);
          this.registrando = false;
        },
        error: (err) => {
          if (err.status === 400) {
            this.codigoInvalido = true;
            this.codigoValido = false;
            this.ui.error(err.error?.error || 'Código inválido');
          } else {
            this.ui.error('Error interno en el servidor');
          }
          this.registrando = false;
        }
      });
  }
}
