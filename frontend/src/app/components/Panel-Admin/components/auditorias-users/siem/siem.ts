import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable, firstValueFrom, forkJoin } from 'rxjs';
import jsPDF from 'jspdf';
import autoTable from 'jspdf-autotable';
import * as XLSX from 'xlsx';
import { ConfirmService } from '../../../../../services/confirm.service';
import { UiNotificationService } from '../../../../../services/ui-notification.service';
import { SistemaConfigService } from '../../../services/sistema-config.service';
import {
  AccionIncidente, Alerta, AlertaDetalle, Escenario, EventoSiem, FaseIncidente, Fuente, Incidente, IncidenteDetalle,
  Indicador, Informe, IpBloqueada, Regla, Resumen, SiemService, Turno
} from './siem.service';

type Modo = 'real' | 'sim';
type Vista = 'panel' | 'incidentes' | 'reglas' | 'indicadores' | 'ips';

const FASES: FaseIncidente[] = ['ABIERTO', 'CONTENIDO', 'ERRADICADO', 'RECUPERADO', 'CERRADO'];
const ESPERA_REAL_MS = 5000;
const ESPERA_SIM_MS = 1000;

@Component({
  selector: 'app-siem',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './siem.html',
  styleUrls: ['../auditorias-users.css', '../auditorias-responsive.css', './siem.css']
})
export class SiemComponent implements OnInit, OnDestroy {
  private api = inject(SiemService);
  private ui = inject(UiNotificationService);
  private confirmar = inject(ConfirmService);
  private config = inject(SistemaConfigService);

  readonly esAdmin = (localStorage.getItem('rol') || '').toUpperCase() === 'ADMINISTRADOR';
  readonly fases = FASES;
  readonly tamPagina = 12;
  readonly periodos = [
    { horas: 1, texto: 'Última hora' },
    { horas: 24, texto: 'Últimas 24 horas' },
    { horas: 168, texto: 'Últimos 7 días' },
    { horas: 720, texto: 'Últimos 30 días' },
    { horas: 0, texto: 'Todo el historial' }
  ];
  readonly motivos = [
    { valor: 'FALSO_POSITIVO', texto: 'Falso positivo' },
    { valor: 'ACTIVIDAD_AUTORIZADA', texto: 'Actividad autorizada' },
    { valor: 'SIN_INDICIOS', texto: 'Evento sin indicios de incidente' }
  ];

  // Navegación
  modo = signal<Modo>('real');
  vista = signal<Vista>('panel');
  horas = signal(24);
  cargando = signal(true);
  sinConexion = signal(false);
  procesando = signal(false);

  // Panel
  resumen = signal<Resumen | null>(null);
  fuentes = signal<Fuente[]>([]);
  eventos = signal<EventoSiem[]>([]);
  totalEventos = signal(0);
  pagina = signal(1);
  fuente = signal('');
  busqueda = signal('');
  alertas = signal<Alerta[]>([]);
  soloAbiertas = signal(true);

  // Triaje
  alerta = signal<AlertaDetalle | null>(null);
  notas = '';
  motivo = 'FALSO_POSITIVO';
  incidenteDestino: number | null = null;

  // Otras vistas
  reglas = signal<Regla[]>([]);
  indicadores = signal<Indicador[]>([]);
  incidentes = signal<Incidente[]>([]);
  incidente = signal<IncidenteDetalle | null>(null);
  ips = signal<IpBloqueada[]>([]);
  informe = signal<Informe | null>(null);
  nuevoIoc = { tipo: 'DOMINIO', valor: '', origen: '', descripcion: '' };
  nuevaIp = { ip: '', motivo: '', horas: 24 };
  notaIncidente = '';
  ipIncidente = '';

  // Simulación
  escenarios = signal<Escenario[]>([]);
  escenario = 's1';
  turno = signal<Turno | null>(null);
  corriendo = signal(false);
  velocidad = signal(1);

  totalPaginas = computed(() => Math.max(1, Math.ceil(this.totalEventos() / this.tamPagina)));
  alertasVisibles = computed(() => this.soloAbiertas() ? this.alertas().filter(a => a.estado === 'ABIERTA') : this.alertas());
  abiertas = computed(() => this.alertas().filter(a => a.estado === 'ABIERTA').length);
  incidentesAbiertos = computed(() => this.incidentes().filter(i => i.estado !== 'CERRADO'));
  simulando = computed(() => this.modo() === 'sim');
  hayDatos = computed(() => this.modo() === 'real' || this.turno() !== null);
  puedeConfigurar = computed(() => this.simulando() ? this.turno()?.estado === 'EN_CURSO' : this.esAdmin);
  descripcionEscenario = computed(() => this.escenarios().find(e => e.codigo === this.turno()?.escenario)?.descripcion ?? '');
  precision = computed(() => {
    const r = this.resumen();
    return r && r.decididas > 0 ? Math.round(((r.correctas ?? 0) / r.decididas) * 100) : null;
  });

  private reloj?: ReturnType<typeof setInterval>;
  private esperaBusqueda?: ReturnType<typeof setTimeout>;
  private generacion = 0; // descarta respuestas de un modo o filtro anterior
  private avanzando = false;

  ngOnInit(): void {
    this.api.fuentes().subscribe({ next: f => this.fuentes.set(f), error: () => this.sinConexion.set(true) });
    this.recargar();
    this.programar();
  }

  ngOnDestroy(): void {
    clearInterval(this.reloj);
    clearTimeout(this.esperaBusqueda);
  }

  // ------------------------------------------------------------------
  // Carga de datos
  // ------------------------------------------------------------------

  private get idTurno(): number | null {
    return this.simulando() ? this.turno()?.idTurno ?? null : null;
  }

  private programar(): void {
    clearInterval(this.reloj);
    this.reloj = setInterval(() => {
      if (this.simulando()) {
        if (this.corriendo()) this.avanzar(this.velocidad());
      } else if (!document.hidden) {
        this.cargarPanel(true);
      }
    }, this.simulando() ? ESPERA_SIM_MS : ESPERA_REAL_MS);
  }

  /** Vuelve a pedir todo lo que muestra la vista actual. */
  recargar(): void {
    this.generacion++;
    if (!this.hayDatos()) {
      this.vaciar();
      return;
    }
    this.cargarPanel(false);
    this.cargarVista();
  }

  private cargarPanel(silencioso: boolean): void {
    const g = this.generacion;
    if (!silencioso) this.cargando.set(true);
    forkJoin({
      resumen: this.api.resumen(this.idTurno, this.horas()),
      eventos: this.api.eventos(this.idTurno, this.horas(), this.fuente(), this.busqueda().trim(), this.pagina(), this.tamPagina),
      alertas: this.api.alertas(this.idTurno),
      incidentes: this.api.incidentes(this.idTurno)
    }).subscribe({
      next: r => {
        if (g !== this.generacion) return;
        this.resumen.set(r.resumen);
        this.eventos.set(r.eventos.eventos);
        this.totalEventos.set(r.eventos.total);
        this.alertas.set(r.alertas);
        this.incidentes.set(r.incidentes);
        this.cargando.set(false);
        this.sinConexion.set(false);
      },
      error: () => {
        if (g !== this.generacion) return;
        this.cargando.set(false);
        this.sinConexion.set(true);
      }
    });
  }

  private cargarVista(): void {
    const g = this.generacion;
    const recibir = <T>(o: Observable<T>, aplicar: (v: T) => void) => o.subscribe({
      next: v => { if (g === this.generacion) aplicar(v); },
      error: e => this.fallo(e)
    });
    switch (this.vista()) {
      case 'reglas': recibir(this.api.reglas(this.idTurno), v => this.reglas.set(v)); break;
      case 'indicadores': recibir(this.api.indicadores(this.idTurno), v => this.indicadores.set(v)); break;
      case 'ips': recibir(this.api.ipsBloqueadas(), v => this.ips.set(v)); break;
    }
  }

  private vaciar(): void {
    this.resumen.set(null);
    this.eventos.set([]);
    this.totalEventos.set(0);
    this.alertas.set([]);
    this.incidentes.set([]);
    this.reglas.set([]);
    this.indicadores.set([]);
    this.cargando.set(false);
  }

  private fallo(e: HttpErrorResponse): void {
    this.ui.error(e?.error?.error || 'No se pudo completar la operación.');
  }

  /** Ejecuta una operación bloqueando los botones mientras responde el servidor. */
  private ejecutar<T>(op: Observable<T>, exito: (v: T) => void): void {
    if (this.procesando()) return;
    this.procesando.set(true);
    op.subscribe({
      next: v => { this.procesando.set(false); exito(v); },
      error: e => { this.procesando.set(false); this.fallo(e); }
    });
  }

  // ------------------------------------------------------------------
  // Navegación y filtros
  // ------------------------------------------------------------------

  cambiarModo(m: Modo): void {
    if (m === this.modo()) return;
    this.corriendo.set(false);
    this.modo.set(m);
    this.pagina.set(1);
    this.fuente.set('');
    this.busqueda.set('');
    if (m === 'sim' && this.vista() === 'ips') this.vista.set('panel');
    this.vaciar();
    this.programar();
    if (m === 'real') {
      this.recargar();
      return;
    }
    this.generacion++;
    this.cargando.set(true);
    forkJoin({ escenarios: this.api.escenarios(), turno: this.api.turnoActual() }).subscribe({
      next: r => {
        this.escenarios.set(r.escenarios);
        this.turno.set(r.turno);
        if (r.turno) this.escenario = r.turno.escenario;
        this.cargando.set(false);
        if (this.simulando()) this.recargar();
      },
      error: e => { this.cargando.set(false); this.fallo(e); }
    });
  }

  cambiarVista(v: Vista): void {
    this.vista.set(v);
    if (this.hayDatos()) this.cargarVista();
  }

  cambiarPeriodo(h: number): void {
    this.horas.set(Number(h));
    this.pagina.set(1);
    this.recargar();
  }

  filtrarFuente(codigo: string): void {
    this.fuente.set(codigo);
    this.pagina.set(1);
    this.recargar();
  }

  buscar(texto: string): void {
    this.busqueda.set(texto);
    clearTimeout(this.esperaBusqueda);
    this.esperaBusqueda = setTimeout(() => {
      this.pagina.set(1);
      this.recargar();
    }, 350);
  }

  irPagina(p: number): void {
    if (p < 1 || p > this.totalPaginas()) return;
    this.pagina.set(p);
    this.recargar();
  }

  // ------------------------------------------------------------------
  // Triaje
  // ------------------------------------------------------------------

  abrirAlerta(a: Alerta): void {
    this.notas = '';
    this.motivo = 'FALSO_POSITIVO';
    this.incidenteDestino = null;
    this.api.alerta(a.idAlerta).subscribe({ next: d => this.alerta.set(d), error: e => this.fallo(e) });
  }

  decidir(decision: 'CERRADA' | 'INCIDENTE'): void {
    const a = this.alerta();
    if (!a) return;
    this.ejecutar(this.api.decidir(a.idAlerta, {
      decision,
      motivo: this.motivo,
      notas: this.notas.trim(),
      idIncidente: decision === 'INCIDENTE' ? this.incidenteDestino : null
    }), d => {
      this.alerta.set(d);
      this.ui.exito(decision === 'CERRADA' ? 'Alerta cerrada sin incidente.' : `Incidente ${d.incidenteCodigo} registrado.`);
      this.cargarPanel(true);
    });
  }

  reabrir(): void {
    const a = this.alerta();
    if (!a) return;
    this.ejecutar(this.api.reabrir(a.idAlerta), d => {
      this.alerta.set(d);
      this.ui.info('La alerta volvió a la cola de triaje.');
      this.cargarPanel(true);
    });
  }

  verIncidenteDeAlerta(): void {
    const id = this.alerta()?.idIncidente;
    if (!id) return;
    this.alerta.set(null);
    this.abrirIncidente(id);
  }

  // ------------------------------------------------------------------
  // Reglas
  // ------------------------------------------------------------------

  guardarRegla(r: Regla): void {
    this.api.guardarRegla(r, this.idTurno).subscribe({
      next: l => {
        this.reglas.set(l);
        this.ui.exito(`Regla ${r.codigo} actualizada.`);
      },
      error: e => { this.fallo(e); this.cargarVista(); }
    });
  }

  // ------------------------------------------------------------------
  // Indicadores e IP
  // ------------------------------------------------------------------

  agregarIndicador(): void {
    this.ejecutar(this.api.crearIndicador(this.nuevoIoc), l => {
      this.indicadores.set(l);
      this.nuevoIoc = { tipo: this.nuevoIoc.tipo, valor: '', origen: '', descripcion: '' };
      this.ui.exito('Indicador registrado. La regla R5 ya lo vigila.');
    });
  }

  alternarIndicador(i: Indicador): void {
    this.ejecutar(this.api.activarIndicador(i.idIndicador, !i.activo), l => this.indicadores.set(l));
  }

  async eliminarIndicador(i: Indicador): Promise<void> {
    if (!await this.confirmar.abrir(`¿Eliminar el indicador ${i.valor}? Dejará de vigilarse.`, 'Eliminar indicador')) return;
    this.ejecutar(this.api.eliminarIndicador(i.idIndicador), l => {
      this.indicadores.set(l);
      this.ui.exito('Indicador eliminado.');
    });
  }

  bloquearIp(): void {
    this.ejecutar(this.api.bloquearIp(this.nuevaIp.ip.trim(), this.nuevaIp.motivo.trim(), Number(this.nuevaIp.horas)), l => {
      this.ips.set(l);
      this.nuevaIp = { ip: '', motivo: '', horas: 24 };
      this.ui.exito('IP bloqueada.');
    });
  }

  async desbloquearIp(b: IpBloqueada): Promise<void> {
    if (!await this.confirmar.abrir(`¿Permitir otra vez el acceso desde ${b.ip}?`, 'Desbloquear IP')) return;
    this.ejecutar(this.api.desbloquearIp(b.idBloqueo), l => {
      this.ips.set(l);
      this.ui.exito('IP desbloqueada.');
    });
  }

  // ------------------------------------------------------------------
  // Incidentes
  // ------------------------------------------------------------------

  abrirIncidente(id: number): void {
    this.notaIncidente = '';
    this.api.incidente(id).subscribe({
      next: d => { this.incidente.set(d); this.ipIncidente = d.ips[0] ?? ''; },
      error: e => this.fallo(e)
    });
  }

  siguienteFase(i: Incidente): FaseIncidente | null {
    return FASES[FASES.indexOf(i.estado) + 1] ?? null;
  }

  indiceFase(f: FaseIncidente): number {
    return FASES.indexOf(f);
  }

  avanzarFase(): void {
    const i = this.incidente();
    const fase = i && this.siguienteFase(i);
    if (!i || !fase) return;
    if (fase === 'CERRADO' && !this.notaIncidente.trim()) {
      this.ui.advertencia('Escribe las lecciones aprendidas para cerrar el incidente.');
      return;
    }
    this.ejecutar(this.api.cambiarFase(i.idIncidente, fase, this.notaIncidente.trim()), d => {
      this.incidente.set(d);
      this.notaIncidente = '';
      this.ui.exito(`Incidente ${d.codigo}: ${this.textoFase(fase)}.`);
      this.cargarPanel(true);
    });
  }

  agregarNota(): void {
    const i = this.incidente();
    if (!i || !this.notaIncidente.trim()) return;
    this.ejecutar(this.api.accionIncidente(i.idIncidente, { accion: 'NOTA', detalle: this.notaIncidente.trim() }), d => {
      this.incidente.set(d);
      this.notaIncidente = '';
    });
  }

  async responder(accion: Exclude<AccionIncidente, 'NOTA'>): Promise<void> {
    const i = this.incidente();
    if (!i) return;
    const textos: Record<string, string> = {
      BLOQUEAR_IP: `¿Bloquear la IP ${this.ipIncidente} durante 24 horas?`,
      CERRAR_SESIONES: `¿Cerrar todas las sesiones activas de ${i.cuentaAfectada}?`,
      SUSPENDER_CUENTA: `¿Suspender la cuenta ${i.cuentaAfectada}? No podrá iniciar sesión hasta reactivarla.`,
      REACTIVAR_CUENTA: `¿Reactivar la cuenta ${i.cuentaAfectada}?`
    };
    const simulado = i.idTurno !== null;
    const mensaje = simulado ? 'Es una simulación: la acción solo se documenta en la bitácora.' : textos[accion];
    if (!await this.confirmar.abrir(mensaje, 'Respuesta al incidente')) return;
    this.ejecutar(this.api.accionIncidente(i.idIncidente, { accion, ip: this.ipIncidente, horas: 24 }), d => {
      this.incidente.set(d);
      this.ui.exito(simulado ? 'Acción documentada en la bitácora.' : 'Acción de contención ejecutada.');
    });
  }

  // ------------------------------------------------------------------
  // Simulación
  // ------------------------------------------------------------------

  async iniciarTurno(): Promise<void> {
    if (this.turno() && !await this.confirmar.abrir('Se descartará el turno actual y empezará uno nuevo.', 'Nuevo turno')) return;
    this.corriendo.set(false);
    this.ejecutar(this.api.iniciarTurno(this.escenario), t => {
      this.turno.set(t);
      this.pagina.set(1);
      this.soloAbiertas.set(true);
      this.corriendo.set(true);
      this.recargar();
    });
  }

  alternarMarcha(): void {
    this.corriendo.update(v => !v);
  }

  avanzar(pasos: number): void {
    const t = this.turno();
    if (!t || t.estado !== 'EN_CURSO' || this.avanzando) return;
    this.avanzando = true;
    this.api.avanzarTurno(t.idTurno, pasos).subscribe({
      next: n => {
        this.avanzando = false;
        if (this.turno()?.idTurno !== n.idTurno) return;
        this.turno.set(n);
        this.cargarPanel(true);
        if (n.estado === 'CERRADO') this.finTurno();
      },
      error: e => { this.avanzando = false; this.corriendo.set(false); this.fallo(e); }
    });
  }

  async cerrarTurno(): Promise<void> {
    const t = this.turno();
    if (!t || !await this.confirmar.abrir('Se cerrará el turno y se mostrará el informe.', 'Cerrar turno')) return;
    this.ejecutar(this.api.cerrarTurno(t.idTurno), n => {
      this.turno.set(n);
      this.finTurno();
    });
  }

  private finTurno(): void {
    this.corriendo.set(false);
    this.ui.info('El turno terminó. Aún puedes decidir las alertas pendientes.');
    // No tapar lo que el analista está revisando.
    if (!this.alerta() && !this.incidente()) this.abrirInforme();
  }

  async descartarTurno(): Promise<void> {
    const t = this.turno();
    if (!t || !await this.confirmar.abrir('Se borrarán los eventos, alertas e incidentes simulados.', 'Borrar simulación')) return;
    this.corriendo.set(false);
    this.ejecutar(this.api.descartarTurno(t.idTurno), () => {
      this.turno.set(null);
      this.recargar();
    });
  }

  // ------------------------------------------------------------------
  // Informe y exportaciones
  // ------------------------------------------------------------------

  abrirInforme(): void {
    this.api.informe(this.idTurno, this.horas()).subscribe({ next: i => this.informe.set(i), error: e => this.fallo(e) });
  }

  tituloInforme(): string {
    const t = this.turno();
    return this.simulando() && t ? `Turno de práctica: ${t.nombre}`
      : `Monitoreo real: ${this.periodos.find(p => p.horas === this.horas())?.texto.toLowerCase()}`;
  }

  exportarEventos(): void {
    this.ejecutar(this.api.exportarEventos(this.idTurno, this.horas(), this.fuente(), this.busqueda().trim()), r => {
      const filas = r.eventos.map(e => ({
        Fecha: this.fecha(e.fechaHora), Fuente: e.fuenteNombre, Host: e.host ?? '', Cuenta: e.cuenta ?? '', Rol: e.rol ?? '',
        Evento: e.accion, Resultado: e.resultado ?? '', IP: e.ip ?? '', 'Ubicación': e.ubicacion ?? '', Detalle: e.detalle ?? ''
      }));
      const hoja = XLSX.utils.json_to_sheet(filas.length ? filas : [{ Aviso: 'Sin eventos' }]);
      const libro = XLSX.utils.book_new();
      XLSX.utils.book_append_sheet(libro, hoja, 'Eventos SIEM');
      XLSX.writeFile(libro, `eventos_siem_${Date.now()}.xlsx`);
      this.ui.exito(`${filas.length} eventos exportados.`);
    });
  }

  async exportarInforme(): Promise<void> {
    const inf = this.informe();
    if (!inf) return;
    const doc = new jsPDF();
    const ancho = doc.internal.pageSize.getWidth();
    const r = inf.resumen;

    const logo = await firstValueFrom(this.config.logo$);
    if (logo) {
      try { doc.addImage(await this.imagenBase64(logo), 'PNG', 14, 10, 18, 18); } catch { /* sin logo */ }
    }
    doc.setFontSize(18).setFont('helvetica', 'bold').setTextColor(0, 51, 153).text('BOLSA DE EMPLEOS', 36, 17);
    doc.setFontSize(9).setFont('helvetica', 'italic').setTextColor(80, 80, 80);
    doc.text('INFORME DE SEGURIDAD (SIEM)', 36, 23);
    doc.text(this.tituloInforme(), 36, 28);
    doc.setFont('helvetica', 'normal').setFontSize(8);
    doc.text(`Generado: ${new Date().toLocaleString('es-EC')}`, ancho - 14, 17, { align: 'right' });
    doc.setDrawColor(200, 200, 220).line(14, 34, ancho - 14, 34);

    const metricas: [string, string | number][] = [
      ['Eventos analizados', r.eventos],
      ['Alertas generadas', r.alertas],
      ['Alertas sin decidir', r.alertasAbiertas],
      ['Incidentes', r.incidentes],
      ['Tiempo medio de detección (MTTD)', this.minutos(r.mttdMin)]
    ];
    if (this.simulando()) {
      metricas.push(['Decisiones de triaje correctas', `${r.correctas ?? 0} de ${r.decididas}`]);
      metricas.push(['Alertas con actividad maliciosa', r.verdaderos ?? 0]);
    } else {
      metricas.push(['Tiempo medio de decisión', this.minutos(r.mttrMin)]);
      metricas.push(['Falsos positivos', r.falsosPositivos]);
    }
    const estilo = { styles: { fontSize: 9, cellPadding: 2.5 }, headStyles: { fillColor: [79, 70, 229] as [number, number, number] } };
    autoTable(doc, { startY: 38, head: [['Indicador', 'Valor']], body: metricas, ...estilo });
    autoTable(doc, {
      head: [['Regla', 'Nombre', 'Severidad', 'Alertas', 'Incidentes', 'Cerradas', 'Abiertas']],
      body: inf.porRegla.map(p => [p.codigo, p.nombre, this.textoSeveridad(p.severidad), p.alertas, p.incidentes, p.cerradas, p.abiertas]),
      ...estilo
    });
    autoTable(doc, { head: [['Fuente', 'Eventos']], body: inf.porFuente.map(f => [f.nombre, f.eventos]), ...estilo });
    if (inf.sinAlerta.length) {
      autoTable(doc, {
        head: [['Hora', 'Actividad maliciosa sin alerta', 'Cuenta', 'Detalle']],
        body: inf.sinAlerta.map(e => [this.fecha(e.fechaHora), e.accion, e.cuenta ?? '', e.detalle ?? '']), ...estilo
      });
    }
    autoTable(doc, { head: [['Lecciones y ajustes recomendados']], body: inf.lecciones.map(l => [l]), ...estilo });

    const paginas = doc.getNumberOfPages();
    for (let i = 1; i <= paginas; i++) {
      doc.setPage(i).setFontSize(8).setTextColor(150);
      doc.text(`Página ${i} de ${paginas} — SIEM | BOLSA DE EMPLEOS`, 14, doc.internal.pageSize.getHeight() - 10);
    }
    doc.save(`informe_siem_${Date.now()}.pdf`);
  }

  private imagenBase64(url: string): Promise<string> {
    return new Promise((resolver, rechazar) => {
      const img = new Image();
      img.crossOrigin = 'anonymous';
      img.onload = () => {
        const c = document.createElement('canvas');
        c.width = img.width;
        c.height = img.height;
        c.getContext('2d')!.drawImage(img, 0, 0);
        resolver(c.toDataURL('image/png'));
      };
      img.onerror = () => rechazar(new Error('logo'));
      img.src = url;
    });
  }

  // ------------------------------------------------------------------
  // Presentación
  // ------------------------------------------------------------------

  fecha(iso: string | null): string {
    if (!iso) return '—';
    return new Date(iso).toLocaleString('es-EC', {
      day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false
    });
  }

  hora(iso: string): string {
    return new Date(iso).toLocaleTimeString('es-EC', { hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false });
  }

  minutos(m: number | null | undefined): string {
    if (m === null || m === undefined) return '—';
    if (m < 1) return `${Math.round(m * 60)} s`;
    return m < 90 ? `${m} min` : `${(m / 60).toFixed(1)} h`;
  }

  textoSeveridad(s: string): string {
    return ({ CRITICA: 'Crítica', ALTA: 'Alta', MEDIA: 'Media', BAJA: 'Baja' } as Record<string, string>)[s] ?? s;
  }

  textoFase(f: string): string {
    return f.charAt(0) + f.slice(1).toLowerCase();
  }

  textoEstadoAlerta(a: Alerta): string {
    if (a.estado === 'ABIERTA') return 'Abierta';
    if (a.estado === 'INCIDENTE') return a.incidenteCodigo ?? 'Incidente';
    return this.motivos.find(m => m.valor === a.motivoCierre)?.texto ?? 'Cerrada';
  }

  accionFase(f: FaseIncidente): string {
    return ({
      ABIERTO: '', CONTENIDO: 'Marcar contenido', ERRADICADO: 'Marcar erradicado', RECUPERADO: 'Marcar recuperado', CERRADO: 'Cerrar incidente'
    })[f];
  }

  claseResultado(r: string | null): string {
    if (r === 'Exitoso') return 'badge-success';
    if (r === 'Fallido' || r === 'Denegado' || r === 'Bloqueado' || r === 'Detectado') return 'badge-error';
    return 'badge-gray';
  }
}
