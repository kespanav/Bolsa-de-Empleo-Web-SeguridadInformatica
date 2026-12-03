import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../../../../../config/api-base';

export type Severidad = 'CRITICA' | 'ALTA' | 'MEDIA' | 'BAJA';
export type FaseIncidente = 'ABIERTO' | 'CONTENIDO' | 'ERRADICADO' | 'RECUPERADO' | 'CERRADO';
export type AccionIncidente = 'NOTA' | 'BLOQUEAR_IP' | 'CERRAR_SESIONES' | 'SUSPENDER_CUENTA' | 'REACTIVAR_CUENTA';

export interface Resumen {
  eventos: number;
  alertas: number;
  alertasAbiertas: number;
  criticasAbiertas: number;
  incidentes: number;
  incidentesAbiertos: number;
  decididas: number;
  falsosPositivos: number;
  mttdMin: number | null;
  mttrMin: number | null;
  // Solo en la simulación, donde se conoce qué eventos eran maliciosos.
  correctas?: number;
  verdaderos?: number;
  noMaliciosas?: number;
  huboAtaque?: boolean;
}

export interface Fuente {
  idFuente: number;
  codigo: string;
  nombre: string;
  descripcion: string;
  icono: string;
}

export interface EventoSiem {
  idEvento: number;
  fechaHora: string;
  fuente: string;
  fuenteNombre: string;
  icono: string;
  codigo: string;
  host: string | null;
  cuenta: string | null;
  rol: string | null;
  accion: string;
  resultado: string | null;
  detalle: string | null;
  ip: string | null;
  ubicacion: string | null;
  dominio: string | null;
}

export interface Alerta {
  idAlerta: number;
  regla: string;
  reglaNombre: string;
  severidad: Severidad;
  entidad: string;
  estado: 'ABIERTA' | 'CERRADA' | 'INCIDENTE';
  fechaDeteccion: string;
  fechaUltimoEvento: string;
  fechaDecision: string | null;
  motivoCierre: string | null;
  notas: string | null;
  idIncidente: number | null;
  incidenteCodigo: string | null;
  analista: string;
  totalEventos: number;
}

export interface AlertaDetalle extends Alerta {
  descripcion: string;
  preguntas: string[];
  eventos: EventoSiem[];
  datosPersonales: boolean;
  usuarioAfectado?: { nombre: string; correo: string; rol: string; estado: string | null; sesionesActivas: number } | null;
  retroalimentacion?: { correcta: boolean; titulo: string; nota: string };
}

export interface Regla {
  idRegla: number;
  codigo: string;
  nombre: string;
  descripcion: string;
  severidad: Severidad;
  activa: boolean;
  umbral: number | null;
  umbralEtiqueta: string | null;
  umbralMin: number;
  umbralMax: number;
  umbralPaso: number;
  excepcionEtiqueta: string | null;
  excepcionActiva: boolean;
  fechaModificacion: string | null;
  modificadoPor: string;
  totalAlertas: number;
}

export interface Indicador {
  idIndicador: number;
  tipo: 'IP' | 'DOMINIO' | 'CUENTA';
  valor: string;
  origen: string;
  descripcion: string | null;
  activo: boolean;
  fechaRegistro: string;
  registradoPor: string;
  coincidencias: number;
}

export interface Incidente {
  idIncidente: number;
  codigo: string;
  titulo: string;
  severidad: Severidad;
  estado: FaseIncidente;
  descripcion: string | null;
  datosPersonales: boolean;
  lecciones: string | null;
  fechaDeclaracion: string;
  fechaCierre: string | null;
  idUsuarioAfectado: number | null;
  idTurno: number | null;
  cuentaAfectada: string | null;
  estadoCuenta: string | null;
  declaradoPor: string;
  totalAlertas: number;
}

export interface IncidenteDetalle extends Incidente {
  alertas: Alerta[];
  ips: string[];
  bitacora: { idBitacora: number; fechaHora: string; fase: string; accion: string; detalle: string | null; usuario: string }[];
}

export interface IpBloqueada {
  idBloqueo: number;
  ip: string;
  motivo: string;
  fechaBloqueo: string;
  fechaExpira: string | null;
  incidente: string | null;
  usuario: string;
}

export interface Turno {
  idTurno: number;
  escenario: string;
  nombre: string;
  estado: 'EN_CURSO' | 'CERRADO';
  tick: number;
  totalTicks: number;
  minuto: number;
  totalMinutos: number;
  hora: string;
}

export interface Escenario {
  codigo: string;
  nombre: string;
  descripcion: string;
}

export interface Informe {
  resumen: Resumen;
  porRegla: { codigo: string; nombre: string; severidad: Severidad; alertas: number; incidentes: number; cerradas: number; abiertas: number }[];
  porFuente: { nombre: string; icono: string; eventos: number }[];
  sinAlerta: { fechaHora: string; accion: string; cuenta: string | null; detalle: string | null }[];
  lecciones: string[];
}

export interface PaginaEventos {
  total: number;
  eventos: EventoSiem[];
}

type Parametros = Record<string, string | number | boolean | null | undefined>;

@Injectable({ providedIn: 'root' })
export class SiemService {
  private http = inject(HttpClient);
  private url = `${API_BASE_URL}/siem`;

  /** Omite los parámetros vacíos: sin "turno" el backend responde con los datos reales. */
  private params(p: Parametros): HttpParams {
    let h = new HttpParams();
    for (const [k, v] of Object.entries(p)) {
      if (v !== null && v !== undefined && v !== '') h = h.set(k, String(v));
    }
    return h;
  }

  private get<T>(ruta: string, p: Parametros = {}): Observable<T> {
    return this.http.get<T>(`${this.url}/${ruta}`, { params: this.params(p) });
  }

  resumen(turno: number | null, horas: number) { return this.get<Resumen>('resumen', { turno, horas }); }
  fuentes() { return this.get<Fuente[]>('fuentes'); }
  eventos(turno: number | null, horas: number, fuente: string, q: string, pagina: number, tam: number) {
    return this.get<PaginaEventos>('eventos', { turno, horas, fuente, q, pagina, tam });
  }
  exportarEventos(turno: number | null, horas: number, fuente: string, q: string) {
    return this.get<PaginaEventos>('eventos/exportar', { turno, horas, fuente, q });
  }
  informe(turno: number | null, horas: number) { return this.get<Informe>('informe', { turno, horas }); }

  alertas(turno: number | null) { return this.get<Alerta[]>('alertas', { turno }); }
  alerta(id: number) { return this.get<AlertaDetalle>(`alertas/${id}`); }
  decidir(id: number, cuerpo: { decision: string; motivo?: string; notas?: string; idIncidente?: number | null }) {
    return this.http.post<AlertaDetalle>(`${this.url}/alertas/${id}/decision`, cuerpo);
  }
  reabrir(id: number) { return this.http.post<AlertaDetalle>(`${this.url}/alertas/${id}/reabrir`, {}); }

  reglas(turno: number | null) { return this.get<Regla[]>('reglas', { turno }); }
  guardarRegla(r: Regla, turno: number | null) {
    return this.http.put<Regla[]>(`${this.url}/reglas/${r.idRegla}`,
      { activa: r.activa, umbral: r.umbral, excepcionActiva: r.excepcionActiva }, { params: this.params({ turno }) });
  }

  indicadores(turno: number | null) { return this.get<Indicador[]>('indicadores', { turno }); }
  crearIndicador(i: { tipo: string; valor: string; origen: string; descripcion: string }) {
    return this.http.post<Indicador[]>(`${this.url}/indicadores`, i);
  }
  activarIndicador(id: number, valor: boolean) {
    return this.http.put<Indicador[]>(`${this.url}/indicadores/${id}/activo`, {}, { params: this.params({ valor }) });
  }
  eliminarIndicador(id: number) { return this.http.delete<Indicador[]>(`${this.url}/indicadores/${id}`); }

  incidentes(turno: number | null) { return this.get<Incidente[]>('incidentes', { turno }); }
  incidente(id: number) { return this.get<IncidenteDetalle>(`incidentes/${id}`); }
  cambiarFase(id: number, estado: FaseIncidente, detalle: string) {
    return this.http.post<IncidenteDetalle>(`${this.url}/incidentes/${id}/estado`, { estado, detalle });
  }
  accionIncidente(id: number, cuerpo: { accion: AccionIncidente; ip?: string; horas?: number; detalle?: string }) {
    return this.http.post<IncidenteDetalle>(`${this.url}/incidentes/${id}/accion`, cuerpo);
  }

  ipsBloqueadas() { return this.get<IpBloqueada[]>('ips-bloqueadas'); }
  bloquearIp(ip: string, motivo: string, horas: number) {
    return this.http.post<IpBloqueada[]>(`${this.url}/ips-bloqueadas`, { ip, motivo, horas });
  }
  desbloquearIp(id: number) { return this.http.delete<IpBloqueada[]>(`${this.url}/ips-bloqueadas/${id}`); }

  escenarios() { return this.get<Escenario[]>('simulacion/escenarios'); }
  turnoActual() { return this.get<Turno | null>('simulacion/actual'); }
  iniciarTurno(escenario: string) {
    return this.http.post<Turno>(`${this.url}/simulacion/iniciar`, {}, { params: this.params({ escenario }) });
  }
  avanzarTurno(id: number, pasos: number) {
    return this.http.post<Turno>(`${this.url}/simulacion/${id}/avanzar`, {}, { params: this.params({ pasos }) });
  }
  cerrarTurno(id: number) { return this.http.post<Turno>(`${this.url}/simulacion/${id}/cerrar`, {}); }
  descartarTurno(id: number) { return this.http.delete<void>(`${this.url}/simulacion/${id}`); }
}
