import { Component, inject, OnInit } from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { RouterOutlet } from "@angular/router";
import { MODULE, Session, Panel, User } from "./api";
import { NoticeComponent } from "./widgets";
@Component({
  selector: "bf-root",
  standalone: true,
  imports: [CommonModule, FormsModule, RouterOutlet, NoticeComponent],
  template: ` <div class="app-shell">
    <aside class="sidebar">
      <a class="brand" [href]="link(module.id === 'opac' ? 8 : 3)"
        ><span class="brand-icon">b.</span
        ><span>BiblioFrame<small>Biblioteca conectada</small></span></a
      >
      <div class="workspace-label">MÓDULOS DE BIBLIOTECA</div>
      <nav aria-label="Módulos">
        @for (m of modules; track m.id; let i = $index) {
          @if (m.id === "opac" || (module.id !== "opac" && (m.id === "consultas" || session.allowed(m.role)))) {
            <a [href]="link(i)" [class.active]="module.id === m.id"
              ><span class="nav-icon">{{ m.icon }}</span
              >{{ m.label }}<span class="nav-arrow">↗</span></a
            >
          }
        }
      </nav>
      <div class="sidebar-bottom">
        <span class="linked-dot"></span> Catálogo BIBFRAME 2.0<br /><small
          >Obras · Ediciones · Ejemplares</small
        >
      </div>
    </aside>
    <div class="main">
      <header class="topbar">
        <span class="breadcrumb"
          >Biblioteca / <strong>{{ module.title }}</strong></span
        >
        <div class="user-menu">
          @if (session.user()) {
            <span class="avatar">{{
              session.user()!.displayName.charAt(0)
            }}</span
            ><span>{{ session.user()!.displayName }}</span
            ><button class="ghost small" (click)="passwordOpen = !passwordOpen">
              Contraseña</button
            ><button class="ghost small" (click)="logout()">Salir</button>
          } @else {
            <span class="public-tag">{{
              module.public ? "Catálogo público" : "Acceso del personal"
            }}</span>
          }
        </div>
      </header>
      <main>
        <div class="page-heading">
          <div>
            <div class="eyebrow">SISTEMA DE GESTIÓN BIBLIOTECARIA</div>
            <h1>{{ module.title }}</h1>
            <p>{{ module.description }}</p>
          </div>
          <span class="module-chip">{{
            module.public ? "OPAC" : "Módulo independiente"
          }}</span>
        </div>
        <bf-notice [error]="error" [message]="message" />
        @if (passwordOpen) {
          <form class="card compact-form" (ngSubmit)="changePassword()">
            <h2>Cambiar contraseña</h2>
            <label
              >Contraseña actual<input
                name="current"
                type="password"
                [(ngModel)]="currentPassword"
                required
                autocomplete="current-password" /></label
            ><label
              >Nueva contraseña<input
                name="new"
                type="password"
                [(ngModel)]="newPassword"
                required
                minlength="12"
                maxlength="72"
                autocomplete="new-password" /></label
            ><button [disabled]="busy">Actualizar y cerrar sesiones</button>
          </form>
        }
        @if (loading) {
          <div class="card loading">Verificando sesión…</div>
        } @else if (
          module.public || (session.user() && session.allowed(module.role))
        ) {
          <router-outlet />
        } @else if (session.user()) {
          <div class="card">
            <h2>Acceso no asignado</h2>
            <p>
              Su cuenta no tiene permisos para este módulo. El administrador
              puede asignarlos desde Usuarios.
            </p>
          </div>
        } @else {
          <div class="login-layout">
            <div class="login-intro">
              <div class="book-symbol">B<span>F</span></div>
              <h2>Tu biblioteca,<br />conectada por conocimiento.</h2>
              <p>
                Accede con la cuenta de personal que te asignó el administrador
                del servidor.
              </p>
              <div class="login-benefits">
                Catálogo semántico · Acervo compartido · Acceso por funciones
              </div>
            </div>
            <form class="card login-form" (ngSubmit)="login()">
              <div class="eyebrow">BIENVENIDO</div>
              <h2>Iniciar sesión</h2>
              <p>{{ module.title }} de biblioteca</p>
              <label
                >Usuario<input
                  name="username"
                  [(ngModel)]="username"
                  required
                  autocomplete="username"
                  autofocus /></label
              ><label
                >Contraseña<input
                  name="password"
                  type="password"
                  [(ngModel)]="password"
                  required
                  autocomplete="current-password" /></label
              ><button [disabled]="busy">
                {{ busy ? "Accediendo…" : "Entrar al módulo →" }}</button
              ><small
                >La sesión dura hasta 8 horas. No hay cuentas de acceso
                predeterminadas.</small
              >
            </form>
          </div>
        }
      </main>
      <footer>
        BiblioFrame 2.1 · Gestión bibliotecaria sobre datos enlazados
      </footer>
    </div>
  </div>`,
})
export class ShellComponent extends Panel implements OnInit {
  module = inject(MODULE);
  session = inject(Session);
  username = "";
  password = "";
  loading = true;
  passwordOpen = false;
  currentPassword = "";
  newPassword = "";
  modules = [
    { id: "analisis", label: "Análisis", role: "ANALYSIS", icon: "◈" },
    { id: "inventario", label: "Inventario", role: "INVENTORY", icon: "▦" },
    { id: "prestamos", label: "Préstamos", role: "LOANS", icon: "⇄" },
    { id: "consultas", label: "Consultas", role: "QUERY", icon: "⌕" },
    {
      id: "administracion",
      label: "Administración",
      role: "ADMIN",
      icon: "⚙",
    },
    {
      id: "adquisiciones",
      label: "Adquisiciones",
      role: "ACQUISITIONS",
      icon: "＋",
    },
    { id: "servicios", label: "Servicios", role: "SERVICES", icon: "◇" },
    { id: "repositorio", label: "Repositorio", role: "REPOSITORY", icon: "▤" },
    { id: "opac", label: "OPAC público", role: "PUBLIC", icon: "⌕" },
  ];
  link(i: number) {
    const u = new URL(window.location.href);
    if(this.modules[i].id !== this.module.id) u.port = String(4201 + i);
    u.pathname = "/";
    u.search = "";
    u.hash = "";
    return u.toString();
  }
  async ngOnInit() {
    if (this.session.token()) {
      try {
        const user = await this.api.get<User>("/auth/me");
        this.session.user.set(user);
      } catch {
        this.session.clear();
      }
    }
    this.loading = false;
  }
  login() {
    this.run(async () => {
      const r = await this.api.post<{ token: string; user: User }>(
        "/auth/login",
        { username: this.username, password: this.password },
      );
      this.session.save(r.token, r.user);
      this.password = "";
    });
  }
  async logout() {
    try {
      await this.api.post("/auth/logout");
    } finally {
      this.session.clear();
      this.passwordOpen = false;
    }
  }
  changePassword() {
    this.run(async () => {
      await this.api.post("/auth/password", {
        currentPassword: this.currentPassword,
        newPassword: this.newPassword,
      });
      this.session.clear();
      this.passwordOpen = false;
      this.currentPassword = "";
      this.newPassword = "";
      this.message = "Contraseña actualizada. Inicie sesión de nuevo.";
    });
  }
}
