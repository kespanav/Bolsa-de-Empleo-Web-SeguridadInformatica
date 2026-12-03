import { Component, Input, Output, EventEmitter, ViewChild, ElementRef, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { UiNotificationService } from '../../../services/ui-notification.service';
import { DocumentoPdfRef, refDocumento } from '../../../utils/documento-storage-url';

@Component({
  selector: 'app-seccion-academica',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './seccion-academica.html',
  styleUrls: ['./seccion-academica.css', '../perfil-secciones-shared.css']
})
export class SeccionAcademicaComponent {
  @Input() titulos: any[] = [];
  @Input() facultades: any[] = [];
  @Input() carrerasNuevoTitulo: any[] = [];

  @Output() onGuardarAcademica = new EventEmitter<{formData: FormData, idEdicion: number | null}>();
  @Output() onEliminar = new EventEmitter<{index: number, id: number}>();
  @Output() onVerPdf = new EventEmitter<DocumentoPdfRef>();
  @Output() onCambioFacultad = new EventEmitter<number>();

  @ViewChild('fileInputAcad') fileInputAcad!: ElementRef;

  modalAcademica = signal(false);
  idEdicionAcademica: number | null = null;

  nuevoTitulo: any = {
    id_facultad: null,
    id_carrera: null,
    fechaGraduacion: '',
    registroSenescyt: '',
    archivoReferencia: null,
    nombreArchivo: ''
  };

  constructor(private ui: UiNotificationService) {}

  abrirModal() {
    if (!this.idEdicionAcademica) {
      this.resetFormulario();
    }
    this.modalAcademica.set(true);
  }

  cerrarModal() {
    this.modalAcademica.set(false);
    this.idEdicionAcademica = null;
    this.resetFormulario();
  }

  resetFormulario() {
    this.nuevoTitulo = {
      id_facultad: null,
      id_carrera: null,
      fechaGraduacion: '',
      registroSenescyt: '',
      archivoReferencia: null,
      nombreArchivo: ''
    };
  }

  // ✅ Corregido: Ahora se dispara cuando el modelo ya cambió
  onFacultadSelect() {
    this.nuevoTitulo.id_carrera = null;
    if (this.nuevoTitulo.id_facultad) {
      this.onCambioFacultad.emit(Number(this.nuevoTitulo.id_facultad));
    }
  }

  editar(titulo: any) {
    this.idEdicionAcademica = titulo.id_academico;

    // ✅ Mejora: Aseguramos formato YYYY-MM-DD para que el input date no salga vacío
    let fechaLimpia = '';
    if (titulo.fechaGraduacion) {
      fechaLimpia = titulo.fechaGraduacion.toString().split('T')[0];
    }

    this.nuevoTitulo = {
      id_facultad: titulo.id_facultad,
      id_carrera: titulo.id_carrera,
      fechaGraduacion: fechaLimpia,
      registroSenescyt: titulo.registroSenescyt || '',
      archivoReferencia: null,
      nombreArchivo: titulo.nombreArchivo || ''
    };

    if (titulo.id_facultad) {
      this.onCambioFacultad.emit(titulo.id_facultad);
    }

    this.abrirModal();
  }

  onFileSelected(event: any): void {
    const file = event.target.files[0];
    if (!file) return;

    if (file.size > 20 * 1024 * 1024) {
      this.ui.error('⚠️ El archivo supera los 20 MB permitidos.');
      return;
    }

    if (file.type !== 'application/pdf') {
      this.ui.advertencia('⚠️ Solo se permiten documentos en formato PDF.');
      return;
    }

    this.nuevoTitulo.archivoReferencia = file;
    this.nuevoTitulo.nombreArchivo = file.name;
  }

  fechaHoy: string = new Date().toISOString().split('T')[0];

  tieneLetras(texto: string): boolean {
    return /[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ]/.test(texto || '');
  }

  esSenescytValido(reg: string): boolean {
    if (!reg || !reg.trim()) return true;
    return /^[0-9\-]+$/.test(reg.trim()) && !this.tieneLetras(reg);
  }

  esFechaFutura(fecha: string): boolean {
    if (!fecha) return false;
    const hoy = new Date();
    hoy.setHours(0, 0, 0, 0);
    const f = new Date(fecha + 'T00:00:00');
    return f > hoy;
  }

  prepararGuardado(): void {
    if (!this.nuevoTitulo.id_facultad || !this.nuevoTitulo.id_carrera) {
      this.ui.advertencia('⚠️ Selección de facultad y carrera obligatoria.');
      return;
    }

    if (!this.nuevoTitulo.fechaGraduacion) {
      this.ui.advertencia('⚠️ La fecha de graduación es requerida.');
      return;
    }

    if (this.esFechaFutura(this.nuevoTitulo.fechaGraduacion)) {
      this.ui.error('⚠️ La fecha de graduación no puede ser una fecha futura.');
      return;
    }

    const senescyt = (this.nuevoTitulo.registroSenescyt || '').trim();
    if (senescyt && this.tieneLetras(senescyt)) {
      this.ui.error('⚠️ El registro SENESCYT no puede contener letras. Solo números y guiones.');
      return;
    }

    if (senescyt && !this.esSenescytValido(senescyt)) {
      this.ui.error('⚠️ El registro SENESCYT solo permite números y guiones.');
      return;
    }

    const formData = new FormData();
    formData.append('idCarrera', this.nuevoTitulo.id_carrera.toString());
    formData.append('fechaGraduacion', this.nuevoTitulo.fechaGraduacion);

    if (senescyt) {
      formData.append('numeroSenescyt', senescyt);
    }

    if (this.nuevoTitulo.archivoReferencia) {
      formData.append('archivo', this.nuevoTitulo.archivoReferencia);
    }

    this.onGuardarAcademica.emit({ formData: formData, idEdicion: this.idEdicionAcademica });
    this.cerrarModal();
  }

  verPdfTitulo(titulo: { nombreArchivo?: string; nombreCarrera?: string }): void {
    if (!titulo?.nombreArchivo) return;
    this.onVerPdf.emit(refDocumento(titulo.nombreArchivo, titulo.nombreCarrera || 'Titulo_Academico'));
  }
}
