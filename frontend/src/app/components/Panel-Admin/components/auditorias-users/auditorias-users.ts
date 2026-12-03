import { Component, ChangeDetectorRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { SiemComponent } from './siem/siem';
import { UsuariosComponent } from './usuarios/usuarios';
import { SesionesComponent } from './sesiones/sesiones';
import { OfertasComponent } from './ofertas/ofertas';
import { PostulantesComponent } from './postulantes/postulantes';
import { RespaldosComponent } from './respaldos/respaldos';

type TabAuditoria = 'siem' | 'usuarios' | 'sesiones' | 'ofertas' | 'postulantes' | 'respaldos';

@Component({
  selector: 'app-admin-usuarios',
  standalone: true,
  imports: [
    CommonModule,
    SiemComponent,
    UsuariosComponent,
    SesionesComponent,
    OfertasComponent,
    PostulantesComponent,
    RespaldosComponent
  ],
  templateUrl: './auditorias-users.html',
  styleUrls: ['./auditorias-users.css', './auditorias-responsive.css']
})
export class AdminUsuariosComponent {
  tabPrincipal: TabAuditoria = 'siem';

  constructor(private cdr: ChangeDetectorRef) {}

  cambiarTabPrincipal(tab: TabAuditoria): void {
    this.tabPrincipal = tab;
    this.cdr.detectChanges();
  }
}
