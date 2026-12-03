import { Component, Input, Output, EventEmitter } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { UiNotificationService } from '../../../services/ui-notification.service';

@Component({
  selector: 'app-form-datos-personales',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './form-datos-personales.html',
  styleUrls: ['./form-datos-personales.css']
})
export class FormDatosPersonalesComponent {
  @Input() perfil: any = {};
  @Input() provincias: any[] = [];
  @Input() ciudades: any[] = [];

  @Output() guardar = new EventEmitter<void>();
  @Output() cambioProvincia = new EventEmitter<void>();
  @Output() inputChange = new EventEmitter<void>();
  fechaMaxima: string = '';
  fechaMinima: string = '';

  ngOnInit() {
    this.configurarFechaMaxima();
  }

  constructor(private notif: UiNotificationService) {}

  onProvinciaChange() {
    this.cambioProvincia.emit();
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

  tieneNumeros(texto: string): boolean {
    return /\d/.test(texto || '');
  }

  esNombreValido(texto: string): boolean {
    if (!texto || !texto.trim()) return false;
    return /^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\s]+$/.test(texto.trim());
  }

  tieneLetras(texto: string): boolean {
    return /[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ]/.test(texto || '');
  }

  esTelefonoValido(telefono: string): boolean {
    if (!telefono || !telefono.trim()) return true;
    return /^[0-9]{10}$/.test(telefono.trim());
  }

  onInputChange() {
    this.inputChange.emit();
  }

  guardarDatos() {
    if (!this.perfil.nombreCompleto || !this.perfil.nombreCompleto.trim()) {
      this.notif.advertencia('⚠️ El nombre completo es obligatorio.');
      return;
    }

    if (this.tieneNumeros(this.perfil.nombreCompleto)) {
      this.notif.error('⚠️ El nombre no puede contener números. Solo se permiten letras.');
      return;
    }

    if (!this.esNombreValido(this.perfil.nombreCompleto)) {
      this.notif.error('⚠️ El nombre solo debe contener letras y espacios.');
      return;
    }

    if (this.perfil.telefono && this.tieneLetras(this.perfil.telefono)) {
      this.notif.error('⚠️ El teléfono no puede contener letras. Solo se permiten números.');
      return;
    }

    if (this.perfil.telefono && !this.esTelefonoValido(this.perfil.telefono)) {
      this.notif.error('⚠️ El teléfono debe tener exactamente 10 dígitos numéricos.');
      return;
    }

    if (!this.esMayorDeEdad(this.perfil.fechaNacimiento)) {
      this.notif.error('⚠️ Debes ser mayor de 18 años para actualizar tu perfil.');
      return;
    }

    if (!this.perfil.id_provincia || !this.perfil.id_ciudad) {
      this.notif.advertencia('⚠️ Debes seleccionar la provincia y la ciudad.');
      return;
    }

    this.guardar.emit();
  }

}
