import { Component, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ReactiveFormsModule, FormsModule } from '@angular/forms';
import { HttpClient } from '@angular/common/http';
import { RouterModule, Router } from '@angular/router';
import { UiNotificationService } from '../../services/ui-notification.service';
import { API_BASE_URL } from '../../config/api-base';


@Component({
  selector: 'app-registro-empresa',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, FormsModule, RouterModule],
  templateUrl: './registro-empresa.html',
  styleUrl: './registro-empresa.css'
})
export class RegistroEmpresaComponent implements OnInit {


  enviandoCodigo: boolean = false;
  codigoValido: boolean = false;
  codigoInvalido: boolean = false;
  correoVerificado: boolean = false;
  registrando: boolean = false;

  provincias: any[] = [];
  ciudades: any[] = [];

  correo: string = '';
  codigoVerificacion: string = '';
  contrasena: string = '';
  nombreEmpresa: string = '';
  ruc: string = '';
  sitioWeb: string = '';
  descripcion: string = '';

  idProvinciaSeleccionada: any = '';
  idCiudad: any = ''; // Este nombre debe coincidir con tu backend


  constructor(private http: HttpClient, private router: Router, private ui: UiNotificationService) {}
  ngOnInit() {
    this.cargarProvincias();
  }

  cargarProvincias() {
    this.http.get<any[]>(`${API_BASE_URL}/ubicaciones/provincias`)
      .subscribe({
        next: (data) => this.provincias = data,
        error: (err) => console.error('Error al cargar provincias', err)
      });
  }


  onProvinciaChange() {
    if (this.idProvinciaSeleccionada) {
      this.http.get<any[]>(`${API_BASE_URL}/ubicaciones/ciudades/${this.idProvinciaSeleccionada}`)
        .subscribe({
          next: (data) => {
            this.ciudades = data;
            this.idCiudad = '';
          },
          error: (err) => console.error('Error al cargar ciudades', err)
        });
    }
  }

  esRucValido(): boolean {
    if (!this.ruc) return false;
    return /^\d{13}$/.test(this.ruc.trim());
  }

  esNombreEmpresaValido(): boolean {
    if (!this.nombreEmpresa) return false;
    const trim = this.nombreEmpresa.trim();
    if (trim.length < 3 || trim.length > 150) return false;
    if (/^\d+$/.test(trim)) return false;
    return /[a-zA-ZáéíóúÁÉÍÓÚñÑ]/.test(trim);
  }

  esSitioWebValido(): boolean {
    if (!this.sitioWeb || this.sitioWeb.trim().length === 0) return true; // Opcional en registro
    const regexUrl = /^(https?:\/\/)?([a-zA-Z0-9-]+\.)+[a-zA-Z]{2,}(\/.*)?$/;
    return regexUrl.test(this.sitioWeb.trim());
  }

  esCorreoValido(): boolean {
    if (!this.correo) return false;
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(this.correo.trim());
  }

  esContrasenaValida(): boolean {
    if (!this.contrasena) return false;
    return this.contrasena.length >= 8;
  }

  // Registro final enviando el objeto que el Controller espera
  registrar() {
    if (!this.esNombreEmpresaValido()) {
      this.ui.advertencia('⚠️ El nombre de la empresa debe contener letras (mínimo 3 caracteres).');
      return;
    }

    if (!this.esRucValido()) {
      this.ui.advertencia('⚠️ El RUC debe contener exactamente 13 dígitos numéricos.');
      return;
    }

    if (!this.esSitioWebValido()) {
      this.ui.advertencia('⚠️ Formato de sitio web inválido (ej: www.miempresa.com o https://miempresa.com).');
      return;
    }

    if (!this.esCorreoValido()) {
      this.ui.advertencia('⚠️ Ingrese un correo electrónico corporativo válido.');
      return;
    }

    if (!this.esContrasenaValida()) {
      this.ui.advertencia('⚠️ La contraseña debe tener al menos 8 caracteres.');
      return;
    }

    if (!this.idCiudad) {
      this.ui.advertencia('⚠️ Debe seleccionar la ubicación (Provincia y Ciudad).');
      return;
    }

    this.registrando = true;
    const payload = {
      correo: this.correo.trim(),
      contrasena: this.contrasena,
      idCiudad: Number(this.idCiudad),
      nombreEmpresa: this.nombreEmpresa.trim(),
      descripcion: this.descripcion ? this.descripcion.trim() : 'Empresa registrada en Bolsa de Empleo UTEQ',
      sitioWeb: this.sitioWeb ? this.sitioWeb.trim() : '',
      ruc: this.ruc.trim()
    };

    this.http.post(`${API_BASE_URL}/registro-empresa/crear`, payload)
      .subscribe({
        next: (res: any) => {
          this.ui.exito(res.mensaje || '¡Empresa registrada con éxito!');
          this.router.navigate(['/login']);
          this.registrando = false;
        },
        error: (err) => {
          this.ui.error('Error: ' + (err.error?.error || 'Error en el servidor'));
          this.registrando = false;
        }
      });
  }
}
