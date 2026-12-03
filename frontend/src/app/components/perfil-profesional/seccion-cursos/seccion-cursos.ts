import { Component, Input, Output, EventEmitter, ViewChild, ElementRef, ChangeDetectorRef, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { UiNotificationService } from '../../../services/ui-notification.service';
import { DocumentoPdfRef, refDocumento } from '../../../utils/documento-storage-url';

@Component({
  selector: 'app-seccion-cursos',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './seccion-cursos.html',
  styleUrls: ['./seccion-cursos.css', '../perfil-secciones-shared.css']
})
export class SeccionCursosComponent {
  @Input() cursos: any[] = [];

  @Output() onGuardarCurso = new EventEmitter<{formData: FormData, idEdicion: number | null}>();
  @Output() onEliminar = new EventEmitter<{index: number, id: number}>();
  @Output() onVerPdf = new EventEmitter<DocumentoPdfRef>();

  @ViewChild('fileInputCurso') fileInputCurso!: ElementRef;

  modalCurso = signal(false);
  idEdicionCurso: number | null = null;
  nuevoCurso: any = {nombre_curso: '', institucion: '', horas_duracion: null, archivo: null, nombreArchivo: ''};

  constructor(private cdr: ChangeDetectorRef, private ui: UiNotificationService) {}

  abrirModal() {
    if (!this.idEdicionCurso) {
      this.nuevoCurso = { nombre_curso: '', institucion: '', horas_duracion: null, archivo: null, nombreArchivo: '' };
    }
    this.modalCurso.set(true);
  }

  cerrarModal() {
    this.modalCurso.set(false);
    this.idEdicionCurso = null;
    this.nuevoCurso = {nombre_curso: '', institucion: '', horas_duracion: null, archivo: null, nombreArchivo: ''};
  }

  editar(curso: any) {
    this.idEdicionCurso = curso.id_curso;
    this.nuevoCurso = {
      nombre_curso: curso.nombre_curso,
      institucion: curso.institucion,
      horas_duracion: curso.horas_duracion,
      archivo: null,
      nombreArchivo: curso.nombreArchivo
    };
    this.abrirModal();
  }

  onFileSelected(event: any): void {
    const file = event.target.files[0];
    if (!file) return;

    const maxSize = 20 * 1024 * 1024;
    if (file.size > maxSize) {
      this.ui.error('⚠️ El certificado es muy pesado. El límite máximo permitido es de 20 MB.');
      event.target.value = '';
      this.nuevoCurso.archivo = null;
      this.nuevoCurso.nombreArchivo = '';
      return;
    }

    if (file.type !== 'application/pdf') {
      this.ui.advertencia('⚠️ Por favor, sube el certificado únicamente en formato PDF.');
      event.target.value = '';
      return;
    }

    this.nuevoCurso.archivo = file;
    this.nuevoCurso.nombreArchivo = file.name;
  }

  tieneSoloNumeros(texto: string): boolean {
    return !!texto && /^\d+$/.test(texto.trim());
  }

  tieneLetras(texto: string): boolean {
    return /[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ]/.test(texto || '');
  }

  prepararGuardado(): void {
    const nombreCurso = (this.nuevoCurso.nombre_curso || '').trim();
    const institucion = (this.nuevoCurso.institucion || '').trim();

    if (!nombreCurso || !institucion) {
      this.ui.advertencia('⚠️ El nombre del curso y la institución son obligatorios.');
      return;
    }

    if (this.tieneSoloNumeros(nombreCurso) || !this.tieneLetras(nombreCurso)) {
      this.ui.error('⚠️ El nombre del curso no puede ser únicamente numérico. Debe contener letras.');
      return;
    }

    if (this.tieneSoloNumeros(institucion) || !this.tieneLetras(institucion)) {
      this.ui.error('⚠️ La institución no puede ser únicamente numérica. Debe contener letras.');
      return;
    }

    if (this.nuevoCurso.horas_duracion !== null && this.nuevoCurso.horas_duracion !== undefined && this.nuevoCurso.horas_duracion !== '') {
      const horas = Number(this.nuevoCurso.horas_duracion);
      if (isNaN(horas) || horas <= 0 || !Number.isInteger(horas)) {
        this.ui.error('⚠️ Las horas de duración deben ser un número entero mayor a cero.');
        return;
      }
    }

    const formData = new FormData();
    formData.append('nombreCurso', nombreCurso);
    formData.append('institucion', institucion);

    if (this.nuevoCurso.horas_duracion) {
      formData.append('horasDuracion', this.nuevoCurso.horas_duracion.toString());
    }
    if (this.nuevoCurso.archivo) {
      formData.append('archivo', this.nuevoCurso.archivo);
    }

    this.onGuardarCurso.emit({ formData: formData, idEdicion: this.idEdicionCurso });
    this.cerrarModal();
  }

  verPdfCurso(item: { nombreArchivo?: string; nombre_curso?: string }): void {
    if (!item?.nombreArchivo) return;
    this.onVerPdf.emit(refDocumento(item.nombreArchivo, item.nombre_curso || 'Certificado_Curso'));
  }
}
