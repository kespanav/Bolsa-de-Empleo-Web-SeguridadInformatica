import { Component, OnInit, ChangeDetectorRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { OfertaService, OfertaLaboralDTO, OfertaHabilidadDTO } from '../../services/oferta.service';
import { Router } from '@angular/router';
import { UiNotificationService } from '../../services/ui-notification.service';

@Component({
  selector: 'app-gestion-ofertas',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './gestion-ofertas.html',
  styleUrls: ['./gestion-ofertas.css']
})
export class GestionOfertasComponent implements OnInit {


  ofertas: OfertaLaboralDTO[] = [];
  listaCategorias: any[] = [];
  listaModalidades: any[] = [];
  listaJornadas: any[] = [];
  listaProvincias: any[] = [];
  listaCiudades: any[] = [];
  listaTiposHabilidad: any[] = [];
  listaHabilidadesFiltradas: any[] = [];
  guardando: boolean = false;

  mostrarFormulario: boolean = false;
  idEmpresaLogueada: number = 0;
  estadoOriginal: string = '';
  textoBusqueda: string = '';
  filtroEstado: string = 'Todos';


  tempIdProvincia: number = 0;
  tempIdTipoHabilidad: number = 0;
  tempIdHabilidad: number = 0;
  tempNivel: string = 'Básico';
  tempObligatorio: boolean = false;
  tempRequisitoManual: string = '';


  nuevaOferta: any;

  fechaHoy: string = '';
  fechaMaxima: string = '';

  constructor(
    private ofertaService: OfertaService,
    private router: Router,
    private cdr: ChangeDetectorRef,
    private ui: UiNotificationService
  ) {
    const hoy = new Date();
    const anio = hoy.getFullYear();
    const mes = String(hoy.getMonth() + 1).padStart(2, '0');
    const dia = String(hoy.getDate()).padStart(2, '0');
    this.fechaHoy = `${anio}-${mes}-${dia}`;

    const max = new Date();
    max.setFullYear(max.getFullYear() + 1);
    const maxAnio = max.getFullYear();
    const maxMes = String(max.getMonth() + 1).padStart(2, '0');
    const maxDia = String(max.getDate()).padStart(2, '0');
    this.fechaMaxima = `${maxAnio}-${maxMes}-${maxDia}`;

    this.nuevaOferta = this.inicializarOferta();
  }

  ngOnInit(): void {
    const idGuardado = localStorage.getItem('idEmpresa');

    if (idGuardado) {
      this.idEmpresaLogueada = Number(idGuardado);
      this.nuevaOferta.idEmpresa = this.idEmpresaLogueada;
      this.cargarOfertas();
      this.cargarCatalogosDinamicos();
    } else {
      this.router.navigate(['/login']);
    }
  }


  cargarOfertas(): void {
    this.ofertaService.obtenerOfertasPorEmpresa(this.idEmpresaLogueada).subscribe({
      next: (datosDelBackend) => {

        const fechaLocal = new Date();
        const anio = fechaLocal.getFullYear();
        const mes = String(fechaLocal.getMonth() + 1).padStart(2, '0');
        const dia = String(fechaLocal.getDate()).padStart(2, '0');
        const hoyStr = `${anio}-${mes}-${dia}`;

        this.ofertas = datosDelBackend.map((oferta: any) => {
          let estadoReal = (oferta.estado_oferta || oferta.estadoOferta || 'pendiente').toLowerCase();
          const fechaCierre = oferta.fecha_cierre || oferta.fechaCierre;

          if (estadoReal !== 'rechazada' && fechaCierre && fechaCierre < hoyStr) {
            estadoReal = 'cerrada';
          }

          return {
            ...oferta,
            estadoOferta: estadoReal,
            fechaCierre: fechaCierre,
            salarioMin: oferta.salario_min || oferta.salarioMin,
            salarioMax: oferta.salario_max || oferta.salarioMax,

            habilidades: typeof oferta.habilidades === 'string'
              ? JSON.parse(oferta.habilidades)
              : oferta.habilidades,

            requisitos_manuales: typeof oferta.requisitos_manuales === 'string'
              ? JSON.parse(oferta.requisitos_manuales)
              : oferta.requisitos_manuales
          };
        });
        this.cdr.detectChanges();
      },
      error: (error) => console.error('Error al cargar ofertas:', error)
    });
  }

  get ofertasFiltradas(): OfertaLaboralDTO[] {
    if (!this.ofertas) return [];

    return this.ofertas.filter((oferta: any) => {
      const titulo = oferta.titulo ? oferta.titulo.toLowerCase() : '';
      const descripcion = oferta.descripcion ? oferta.descripcion.toLowerCase() : '';
      const texto = this.textoBusqueda ? this.textoBusqueda.toLowerCase().trim() : '';

      const coincideTexto = texto === '' || titulo.includes(texto) || descripcion.includes(texto);

      const estadoReal = (oferta.estadoOferta || oferta.estado_oferta || 'pendiente').toString().toLowerCase();
      const estadoFiltro = this.filtroEstado.toLowerCase();

      let coincideEstado = false;

      if (estadoFiltro === 'todos') {
        coincideEstado = true;
      }
      else if (estadoFiltro === 'aprobado' && (estadoReal === 'aprobado' || estadoReal === 'activa')) {
        coincideEstado = true;
      }
      else if (estadoFiltro === 'rechazada' && (estadoReal === 'rechazada' || estadoReal === 'rechazado')) {
        coincideEstado = true;
      }
      else if (estadoFiltro === 'cerrada' && estadoReal === 'cerrada') {
        coincideEstado = true;
      }
      else if (estadoFiltro === 'pendiente' && estadoReal === 'pendiente') {
        coincideEstado = true;
      }
      return coincideTexto && coincideEstado;
    });
  }

  cargarCatalogosDinamicos() {
    this.ofertaService.obtenerCategorias().subscribe(res => this.listaCategorias = res);
    this.ofertaService.obtenerModalidades().subscribe(res => this.listaModalidades = res);
    this.ofertaService.obtenerJornadas().subscribe(res => this.listaJornadas = res);
    this.ofertaService.obtenerProvincias().subscribe(res => this.listaProvincias = res);
    this.ofertaService.obtenerTiposHabilidad().subscribe(res => this.listaTiposHabilidad = res);
  }


  onProvinciaChange() {
    this.nuevaOferta.idCiudad = null;
    this.listaCiudades = [];

    if (this.tempIdProvincia > 0) {
      this.ofertaService.obtenerProvinciasPorCiudad(this.tempIdProvincia).subscribe(res => {
        this.listaCiudades = res;
      });
    }
  }

  onTipoHabilidadChange() {
    this.tempIdHabilidad = 0;
    this.listaHabilidadesFiltradas = [];

    if (this.tempIdTipoHabilidad > 0) {
      this.ofertaService.obtenerHabilidadesPorTipo(this.tempIdTipoHabilidad).subscribe(res => {
        this.listaHabilidadesFiltradas = res;
      });
    }
  }


  inicializarOferta() {
    return {
      idOferta: null,
      idEmpresa: this.idEmpresaLogueada || 0,
      idModalidad: 1,
      idCategoria: 1,
      idJornada: 1,
      idProvincia: 0,
      idCiudad: null,
      titulo: '',
      descripcion: '',
      salarioMin: null,
      salarioMax: null,
      cantidadVacantes: 1,
      experienciaMinima: 0,
      fechaCierre: '',
      estadoOferta: 'pendiente',
      habilidades: [],
      requisitos_manuales: []
    };
  }

  abrirFormulario() {
    this.nuevaOferta = this.inicializarOferta();
    this.tempIdProvincia = 0;
    this.listaCiudades = [];
    this.estadoOriginal = 'pendiente';
    this.mostrarFormulario = true;
  }

  cerrarFormulario() {
    this.mostrarFormulario = false;
  }

  editarOferta(ofertaSeleccionada: any) {

    const oferta = JSON.parse(JSON.stringify(ofertaSeleccionada));
    const estadoReal = (oferta.estado_oferta || oferta.estadoOferta || 'pendiente').toLowerCase();

    this.estadoOriginal = estadoReal;


    this.nuevaOferta = {
      idOferta: oferta.id_oferta || oferta.idOferta,
      idEmpresa: oferta.id_empresa || oferta.idEmpresa,
      idModalidad: Number(oferta.id_modalidad || oferta.idModalidad || 0),
      idCategoria: Number(oferta.id_categoria || oferta.idCategoria || 0),
      idJornada: Number(oferta.id_jornada || oferta.idJornada || 0),
      idProvincia: Number(oferta.id_provincia || oferta.idProvincia || 0),
      idCiudad: null,
      titulo: oferta.titulo,
      descripcion: oferta.descripcion,
      salarioMin: oferta.salario_min || oferta.salarioMin,
      salarioMax: oferta.salario_max || oferta.salarioMax,
      cantidadVacantes: oferta.cantidad_vacantes || oferta.cantidadVacantes,
      experienciaMinima: oferta.experiencia_minima || oferta.experienciaMinima,
      fechaCierre: oferta.fecha_cierre || oferta.fechaCierre || '',
      estadoOferta: estadoReal,
      habilidades: oferta.habilidades || [],
      requisitos_manuales: oferta.requisitos_manuales || []
    };

    this.tempIdProvincia = this.nuevaOferta.idProvincia;


    if (this.tempIdProvincia > 0) {
      this.ofertaService.obtenerProvinciasPorCiudad(this.tempIdProvincia).subscribe(res => {
        this.listaCiudades = res;
        setTimeout(() => {
          this.nuevaOferta.idCiudad = Number(oferta.id_ciudad || oferta.idCiudad || 0);
          this.cdr.detectChanges();
        }, 50);
      });
    } else {
      this.listaCiudades = [];
    }

    this.mostrarFormulario = true;
  }


  agregarSkill() {
    if (Number(this.tempIdHabilidad) > 0) {
      const habilidadSeleccionada = this.listaHabilidadesFiltradas.find(h => h.idHabilidad == this.tempIdHabilidad);
      const nombreHab = habilidadSeleccionada ? habilidadSeleccionada.nombreHabilidad : 'Desconocida';

      const skill: OfertaHabilidadDTO = {
        idHabilidad: Number(this.tempIdHabilidad),
        nivelRequerido: this.tempNivel,
        esObligatorio: this.tempObligatorio,
        nombreHabilidad: nombreHab
      };

      this.nuevaOferta.habilidades.push(skill);


      this.tempIdTipoHabilidad = 0;
      this.listaHabilidadesFiltradas = [];
      this.tempIdHabilidad = 0;
      this.tempNivel = 'Básico';
      this.tempObligatorio = false;
    }
  }

  removerSkill(index: number) {
    this.nuevaOferta.habilidades.splice(index, 1);
  }


  validarFormulario(): boolean {
    const o = this.nuevaOferta;

    if (!this.esTituloValido()) {
      this.ui.advertencia('⚠️ El título es obligatorio (mínimo 5 caracteres), debe contener letras y no puede ser solo números.');
      return false;
    }

    if (!this.esExperienciaValida()) {
      this.ui.advertencia('⚠️ La experiencia mínima debe ser un valor entre 0 y 40 años.');
      return false;
    }

    if (!this.esVacantesValida()) {
      this.ui.advertencia('⚠️ La cantidad de vacantes debe estar entre 1 y 500.');
      return false;
    }

    if (!this.tempIdProvincia || !o.idCiudad || Number(o.idCiudad) <= 0) {
      this.ui.advertencia('⚠️ Debe seleccionar la ubicación (Provincia y Ciudad).');
      return false;
    }

    if (o.salarioMin !== null && o.salarioMin !== undefined && o.salarioMin !== '') {
      if (Number(o.salarioMin) <= 0) {
        this.ui.advertencia('⚠️ El salario mínimo debe ser mayor a $0.');
        return false;
      }
    }

    if (o.salarioMax !== null && o.salarioMax !== undefined && o.salarioMax !== '') {
      if (Number(o.salarioMax) <= 0) {
        this.ui.advertencia('⚠️ El salario máximo debe ser mayor a $0.');
        return false;
      }
    }

    if (o.salarioMin && o.salarioMax && Number(o.salarioMin) > Number(o.salarioMax)) {
      this.ui.advertencia('⚠️ El salario mínimo no puede ser mayor al salario máximo.');
      return false;
    }

    if (!this.esDescripcionValida()) {
      this.ui.advertencia('⚠️ La descripción de la oferta es obligatoria (mínimo 20 caracteres) y no puede ser solo números.');
      return false;
    }

    if (!this.esFechaCierreValida()) {
      this.ui.advertencia('⚠️ La fecha de cierre es obligatoria, no puede ser anterior a hoy ni superar 1 año en el futuro.');
      return false;
    }

    if (!o.habilidades || o.habilidades.length === 0) {
      this.ui.advertencia('⚠️ Debe agregar al menos 1 habilidad técnica requerida para el puesto.');
      return false;
    }

    return true;
  }

  esTituloValido(): boolean {
    if (!this.nuevaOferta?.titulo) return false;
    const trim = this.nuevaOferta.titulo.trim();
    if (trim.length < 5 || trim.length > 150) return false;
    if (/^\d+$/.test(trim)) return false;
    return /[a-zA-ZáéíóúÁÉÍÓÚñÑ]/.test(trim);
  }

  esSalarioMinValido(): boolean {
    const s = this.nuevaOferta?.salarioMin;
    if (s === null || s === undefined || s === '') return true; // Si es opcional
    return Number(s) > 0;
  }

  esSalarioMaxValido(): boolean {
    const s = this.nuevaOferta?.salarioMax;
    if (s === null || s === undefined || s === '') return true;
    if (Number(s) <= 0) return false;
    if (this.nuevaOferta?.salarioMin && Number(this.nuevaOferta.salarioMin) > Number(s)) return false;
    return true;
  }

  esVacantesValida(): boolean {
    const v = this.nuevaOferta?.cantidadVacantes;
    if (v === null || v === undefined || v === '') return false;
    const n = Number(v);
    return Number.isInteger(n) && n >= 1 && n <= 500;
  }

  esExperienciaValida(): boolean {
    const e = this.nuevaOferta?.experienciaMinima;
    if (e === null || e === undefined || e === '') return false;
    const n = Number(e);
    return Number.isInteger(n) && n >= 0 && n <= 40;
  }

  esDescripcionValida(): boolean {
    if (!this.nuevaOferta?.descripcion) return false;
    const trim = this.nuevaOferta.descripcion.trim();
    if (trim.length < 20) return false;
    if (/^\d+$/.test(trim)) return false;
    return true;
  }

  esFechaCierreValida(): boolean {
    if (!this.nuevaOferta?.fechaCierre) return false;
    const partesFecha = this.nuevaOferta.fechaCierre.split('-');
    if (partesFecha.length !== 3) return false;
    const fechaC = new Date(Number(partesFecha[0]), Number(partesFecha[1]) - 1, Number(partesFecha[2]));
    fechaC.setHours(0, 0, 0, 0);

    const hoy = new Date();
    hoy.setHours(0, 0, 0, 0);

    if (fechaC.getTime() < hoy.getTime()) return false;

    const limiteFuturo = new Date();
    limiteFuturo.setFullYear(hoy.getFullYear() + 1);
    if (fechaC.getTime() > limiteFuturo.getTime()) return false;

    return true;
  }

  agregarRequisitoManual() {
    const txt = this.tempRequisitoManual ? this.tempRequisitoManual.trim() : '';
    if (txt.length < 3) {
      this.ui.advertencia('⚠️ El requisito debe tener al menos 3 caracteres.');
      return;
    }
    if (/^\d+$/.test(txt)) {
      this.ui.advertencia('⚠️ El requisito no puede ser solo numérico.');
      return;
    }
    this.nuevaOferta.requisitos_manuales.push({ descripcion: txt });
    this.tempRequisitoManual = '';
  }

  removerRequisitoManual(index: number) {
    this.nuevaOferta.requisitos_manuales.splice(index, 1);
  }

  guardar() {
    if (!this.validarFormulario()) {
      return;
    }
    this.guardando = true;
    this.ofertaService.crearOferta(this.nuevaOferta).subscribe({
      next: () => {
        this.ui.exito('¡Oferta guardada con éxito!');
        this.cerrarFormulario();
        this.cargarOfertas();
        this.guardando = false;
      },
      error: (err) => {
        if (err.status === 200 || err.status === 201) {
          this.ui.exito('¡Oferta guardada con éxito!');
          this.cerrarFormulario();
          this.cargarOfertas();
        } else {
          console.error("Detalle del error al guardar:", err);
          const mensajeReal = err.error?.error || err.error?.message || 'Error al guardar la oferta. Revisa la consola.';
          this.ui.error(`⚠️ ${mensajeReal}`);
          this.guardando = false;
        }
      }
    });
  }
}
