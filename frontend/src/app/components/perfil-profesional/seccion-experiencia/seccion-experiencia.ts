import { Component, Input, Output, EventEmitter, ViewChild, ElementRef, ChangeDetectorRef, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';


import { UiNotificationService } from '../../../services/ui-notification.service';
import { DocumentoPdfRef, refDocumento } from '../../../utils/documento-storage-url';

@Component({
  selector: 'app-seccion-experiencia',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './seccion-experiencia.html',
  styleUrls: ['./seccion-experiencia.css', '../perfil-secciones-shared.css']
})
export class SeccionExperienciaComponent {

  @Input() experiencias: any[] = [];
  @Input() provincias: any[] = [];
  @Input() ciudadesExp: any[] = [];
  @Input() categorias: any[] = [];
  @Input() cargosDisponibles: any[] = [];
  @Input() empresasDisponibles: any[] = [];

  @Output() onGuardarExperiencia = new EventEmitter<{formData: FormData, idEdicion: number | null}>();
  @Output() onEliminar = new EventEmitter<{index: number, id: number}>();
  @Output() onVerPdf = new EventEmitter<DocumentoPdfRef>();

  @Output() onBuscarCargo = new EventEmitter<string>();
  @Output() onBuscarEmpresa = new EventEmitter<string>();
  @Output() onCambioProvincia = new EventEmitter<number>();
  @Output() onCrearCargo = new EventEmitter<{nombre: string, callback: (res: any) => void}>();
  @Output() onCrearEmpresa = new EventEmitter<{empresa: any, callback: (res: any) => void}>();

  @ViewChild('fileInputExp') fileInputExp!: ElementRef;

  modalExperiencia = signal(false);
  idEdicionExperiencia: number | null = null;
  mostrarNuevoCargo: boolean = false;
  mostrarNuevaEmpresa: boolean = false;
  busquedaCargoTexto: string = '';
  busquedaEmpresaTexto: string = '';
  nuevoNombreCargo: string = '';
  cargoActual: number | null = null;
  cargosTemporales: any[] = [];

  nuevaEmpresaObj: any = {nombre_empresa: '', ruc: '', id_categoria: null};
  nuevaExperiencia: any = {
    id_empresa_catalogo: null, id_provincia: null, id_ciudad: null,
    fecha_inicio: '', fecha_fin: '', descripcion: '', archivo_comprobante: null, nombreArchivo: ''
  };


  constructor(private cdr: ChangeDetectorRef, private ui: UiNotificationService) {}

  abrirModal() {
    if (!this.idEdicionExperiencia) {
      this.mostrarNuevoCargo = false;
      this.mostrarNuevaEmpresa = false;
      this.busquedaCargoTexto = '';
      this.busquedaEmpresaTexto = '';
      this.cargosTemporales = [];
      this.nuevaEmpresaObj = { nombre_empresa: '', ruc: '', id_categoria: null };
      this.nuevaExperiencia = {
        id_empresa_catalogo: null, id_provincia: null, id_ciudad: null,
        fecha_inicio: '', fecha_fin: '', descripcion: '', archivo_comprobante: null, nombreArchivo: ''
      };
    }
    this.modalExperiencia.set(true);
  }

  cerrarModal() {
    this.modalExperiencia.set(false);
    this.idEdicionExperiencia = null;
    this.mostrarNuevoCargo = false;
    this.mostrarNuevaEmpresa = false;
    this.busquedaCargoTexto = '';
    this.busquedaEmpresaTexto = '';
    this.cargosTemporales = [];
    this.nuevaEmpresaObj = {nombre_empresa: '', ruc: '', id_categoria: null};
    this.nuevaExperiencia = {
      id_empresa_catalogo: null, id_provincia: null, id_ciudad: null,
      fecha_inicio: '', fecha_fin: '', descripcion: '', archivo_comprobante: null, nombreArchivo: ''
    };
  }

  editar(exp: any) {
    this.idEdicionExperiencia = exp.id_exp_laboral;
    this.nuevaExperiencia = {
      id_empresa_catalogo: exp.id_empresa_catalogo, id_provincia: exp.id_provincia, id_ciudad: exp.id_ciudad,
      fecha_inicio: exp.fecha_inicio, fecha_fin: exp.fecha_fin, descripcion: exp.descripcion,
      archivo_comprobante: null, nombreArchivo: exp.nombreArchivo
    };
    this.busquedaEmpresaTexto = exp.nombre_empresa;
    this.cargosTemporales = exp.cargos ? [...exp.cargos] : [];

    if (exp.id_provincia) {
      this.onCambioProvincia.emit(exp.id_provincia);
    }
    this.abrirModal();
  }


  buscarCargoLocal(event: any) {
    const termino = event.target?.value || '';
    this.onBuscarCargo.emit(termino);
  }

  seleccionarCargoPred(cargo: any) {
    this.cargoActual = cargo.idCargo;
    this.busquedaCargoTexto = cargo.nombreCargo;
    this.cargosDisponibles = [];
  }

  agregarCargoTemporal() {
    if (this.cargoActual) {
      this.cargosTemporales.push({id_cargo: this.cargoActual, nombre_cargo: this.busquedaCargoTexto});
      this.cargoActual = null;
      this.busquedaCargoTexto = '';
    }
  }

  eliminarCargoTemporal(index: number) {
    this.cargosTemporales.splice(index, 1);
  }

  cargoTieneSoloNumeros(cargo: string): boolean {
    return !!cargo && /^\d+$/.test(cargo.trim());
  }

  cargoTieneLetras(cargo: string): boolean {
    return /[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ]/.test(cargo || '');
  }

  rucTieneLetras(ruc: string): boolean {
    return /[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ]/.test(ruc || '');
  }

  esRucValido(ruc: string): boolean {
    if (!ruc || !ruc.trim()) return true;
    return /^[0-9]{13}$/.test(ruc.trim());
  }

  guardarNuevoCargoLocal() {
    const cargo = (this.nuevoNombreCargo || '').trim();
    if (!cargo) {
      this.ui.advertencia('⚠️ El nombre del cargo no puede estar vacío.');
      return;
    }

    if (this.cargoTieneSoloNumeros(cargo) || !this.cargoTieneLetras(cargo)) {
      this.ui.error('⚠️ El nombre del cargo debe contener letras, no puede ser únicamente numérico.');
      return;
    }

    this.onCrearCargo.emit({
      nombre: cargo,
      callback: (res: any) => {
        this.cargoActual = res.idCargo;
        this.busquedaCargoTexto = res.nombreCargo;
        this.agregarCargoTemporal();
        this.mostrarNuevoCargo = false;
        this.nuevoNombreCargo = '';
        this.cdr.detectChanges();
      }
    });
  }


  buscarEmpresaLocal(event: any) {
    const termino = event.target?.value || '';
    this.onBuscarEmpresa.emit(termino);
  }

  seleccionarEmpresaPred(empresa: any) {
    this.nuevaExperiencia.id_empresa_catalogo = empresa.idEmpresaCatalogo;
    this.busquedaEmpresaTexto = empresa.nombreEmpresa;
    this.empresasDisponibles = [];
  }

  guardarNuevaEmpresaLocal() {
    const nombreEmp = (this.nuevaEmpresaObj.nombre_empresa || '').trim();
    if (!nombreEmp) {
      this.ui.advertencia('⚠️ El nombre de la empresa es obligatorio.');
      return;
    }

    if (!/[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ]/.test(nombreEmp)) {
      this.ui.error('⚠️ El nombre de la empresa debe contener letras.');
      return;
    }

    const ruc = (this.nuevaEmpresaObj.ruc || '').trim();
    if (ruc) {
      if (this.rucTieneLetras(ruc)) {
        this.ui.error('⚠️ El RUC no puede contener letras. Solo números.');
        return;
      }
      if (!this.esRucValido(ruc)) {
        this.ui.error('⚠️ El RUC debe contener exactamente 13 dígitos numéricos.');
        return;
      }
    }

    this.onCrearEmpresa.emit({
      empresa: {
        ...this.nuevaEmpresaObj,
        nombre_empresa: nombreEmp,
        ruc: ruc || null
      },
      callback: (res: any) => {
        this.nuevaExperiencia.id_empresa_catalogo = res.idEmpresaCatalogo;
        this.busquedaEmpresaTexto = res.nombreEmpresa;
        this.mostrarNuevaEmpresa = false;
        this.nuevaEmpresaObj = {nombre_empresa: '', ruc: '', id_categoria: null};
        this.cdr.detectChanges();
      }
    });
  }


  onFileSelected(event: any) {
    const file = event.target.files[0];
    if (!file) return;


    const maxSize = 20 * 1024 * 1024;
    if (file.size > maxSize) {
      this.ui.error('⚠️ El certificado es muy pesado. El límite máximo permitido es de 20 MB.');
      event.target.value = '';
      this.nuevaExperiencia.archivo_comprobante = null;
      this.nuevaExperiencia.nombreArchivo = '';
      return;
    }


    if (file.type !== 'application/pdf') {
      this.ui.advertencia('⚠️ Por favor, sube el certificado de experiencia únicamente en formato PDF.');
      event.target.value = '';
      return;
    }

    this.nuevaExperiencia.archivo_comprobante = file;
    this.nuevaExperiencia.nombreArchivo = file.name;
  }

  fechaHoy: string = new Date().toISOString().split('T')[0];

  esFechaFutura(fecha: string): boolean {
    if (!fecha) return false;
    const hoy = new Date();
    hoy.setHours(0, 0, 0, 0);
    const f = new Date(fecha + 'T00:00:00');
    return f > hoy;
  }

  esRangoFechasInvalido(fInicio: string, fFin: string): boolean {
    if (!fInicio || !fFin) return false;
    return new Date(fInicio + 'T00:00:00') > new Date(fFin + 'T00:00:00');
  }

  provinciaCambio() {
    this.nuevaExperiencia.id_ciudad = null;
    if (this.nuevaExperiencia.id_provincia) {
      this.onCambioProvincia.emit(this.nuevaExperiencia.id_provincia);
    }
  }


  prepararGuardado() {
    if (this.cargosTemporales.length === 0 || !this.nuevaExperiencia.id_empresa_catalogo || !this.nuevaExperiencia.id_ciudad) {
      this.ui.advertencia('⚠️ Agrega al menos un cargo, la empresa y la ciudad donde trabajaste.');
      return;
    }

    if (!this.nuevaExperiencia.fecha_inicio) {
      this.ui.advertencia('⚠️ La fecha de inicio es obligatoria.');
      return;
    }

    if (this.esFechaFutura(this.nuevaExperiencia.fecha_inicio)) {
      this.ui.error('⚠️ La fecha de inicio no puede ser una fecha futura.');
      return;
    }

    if (this.nuevaExperiencia.fecha_fin) {
      if (this.esFechaFutura(this.nuevaExperiencia.fecha_fin)) {
        this.ui.error('⚠️ La fecha de fin no puede ser una fecha futura.');
        return;
      }

      if (this.esRangoFechasInvalido(this.nuevaExperiencia.fecha_inicio, this.nuevaExperiencia.fecha_fin)) {
        this.ui.error('⚠️ La fecha de inicio no puede ser posterior a la fecha de fin.');
        return;
      }
    }

    const formData = new FormData();
    this.cargosTemporales.forEach(cargo => {
      formData.append('cargosIds', String(cargo.id_cargo));
    });
    formData.append('idEmpresaCatalogo', this.nuevaExperiencia.id_empresa_catalogo.toString());
    formData.append('fechaInicio', this.nuevaExperiencia.fecha_inicio);
    if (this.nuevaExperiencia.fecha_fin) formData.append('fechaFin', this.nuevaExperiencia.fecha_fin);
    formData.append('descripcion', this.nuevaExperiencia.descripcion || '');
    formData.append('idCiudad', this.nuevaExperiencia.id_ciudad.toString());
    if (this.nuevaExperiencia.archivo_comprobante) formData.append('archivo', this.nuevaExperiencia.archivo_comprobante);

    this.onGuardarExperiencia.emit({ formData: formData, idEdicion: this.idEdicionExperiencia });
    this.cerrarModal();
  }

  verPdfExperiencia(item: { nombreArchivo?: string; nombre_empresa?: string }): void {
    if (!item?.nombreArchivo) return;
    this.onVerPdf.emit(refDocumento(item.nombreArchivo, item.nombre_empresa || 'Experiencia_Laboral'));
  }
}
