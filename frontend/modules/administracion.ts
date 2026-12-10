import { ReportsComponent } from "../shared/reports";
import { OperationsComponent } from "../shared/operations";
import { Component, OnInit } from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { Panel, emptyPage, Session } from "../shared/api";
import { PagebarComponent, NoticeComponent } from "../shared/widgets";
import { inject } from "@angular/core";
@Component({
  standalone: true,
  imports: [
    ReportsComponent,
    OperationsComponent,
    CommonModule,
    FormsModule,
    PagebarComponent,
    NoticeComponent,
  ],
  templateUrl: "./administracion.html",
})
export class AdminComponent extends Panel implements OnInit {
  session = inject(Session);
  tab = "dashboard";
  dashboard: any = null;
  users: any[] = [];
  libraries: any[] = [];
  policy: any = null;
  audits = emptyPage();
  user: any = this.blank();
  editing = false;
  libraryCode = "";
  libraryName = "";
  rdfStatus: any = null;
  report = "catalog";
  roles = [
    { key: "ADMIN", label: "Administración" },
    { key: "ANALYSIS", label: "Análisis" },
    { key: "INVENTORY", label: "Inventario" },
    { key: "LOANS", label: "Préstamos" },
    { key: "ACQUISITIONS", label: "Adquisiciones" },
    { key: "SERVICES", label: "Servicios" },
    { key: "QUERY", label: "Consultas" },
    { key: "REPOSITORY", label: "Repositorio" },
    { key: "REPOSITORY_REVIEW", label: "Revisión del repositorio" },
  ];
  blank() {
    return {
      id: "",
      username: "",
      displayName: "",
      password: "",
      active: true,
      roles: ["ANALYSIS"] as string[],
    };
  }
  ngOnInit() {
    this.refresh();
  }
  refresh() {
    this.run(async () => {
      this.dashboard = await this.api.get("/admin/dashboard");
      this.rdfStatus = await this.api.get("/rdf/status");
    });
  }
  switchTab(tab: string) {
    this.tab = tab;
    this.run(async () => {
      if (tab === "users") this.users = await this.api.get("/admin/users");
      if (tab === "settings") {
        this.policy = await this.api.get("/admin/policy");
        this.libraries = await this.api.get("/reference/libraries");
      }
      if (tab === "audit") this.audits = await this.api.get("/admin/audit");
    });
  }
  newUser() {
    this.user = this.blank();
    this.editing = true;
  }
  editUser(u: any) {
    this.user = { ...u, password: "", roles: [...u.roles] };
    this.editing = true;
  }
  toggle(role: string, checked: boolean) {
    this.user.roles = checked
      ? [...this.user.roles, role]
      : this.user.roles.filter((x: string) => x !== role);
  }
  saveUser() {
    this.run(async () => {
      const self = this.user.id === this.session.user()?.id;
      if (this.user.id)
        await this.api.put("/admin/users/" + this.user.id, this.user);
      else await this.api.post("/admin/users", this.user);
      this.editing = false;
      if (self) {
        this.session.clear();
        return;
      }
      this.users = await this.api.get("/admin/users");
      this.message =
        "Cuenta guardada. Sus sesiones anteriores fueron revocadas.";
    });
  }
  savePolicy() {
    this.run(async () => {
      await this.api.put("/admin/policy", this.policy);
      this.message =
        "Política actualizada. La tarifa de los préstamos existentes conserva su valor original.";
    });
  }
  addLibrary() {
    this.run(async () => {
      await this.api.post("/admin/libraries", {
        code: this.libraryCode,
        name: this.libraryName,
      });
      this.libraries = await this.api.get("/reference/libraries");
      this.libraryCode = "";
      this.libraryName = "";
      this.message = "Biblioteca creada.";
    });
  }
  auditPage(page: number) {
    this.run(async () => {
      this.audits = await this.api.get("/admin/audit", { page });
    });
  }
  rebuild() {
    this.run(async () => {
      const r = await this.api.post("/admin/rdf/rebuild");
      this.rdfStatus = await this.api.get("/rdf/status");
      this.message =
        r.queued + " obras incorporadas a la cola de reconstrucción.";
    });
  }
  csv() {
    this.run(async () => {
      await this.api.download(
        "/admin/reports/" + this.report,
        "biblioframe-" + this.report + ".csv",
      );
      this.message = "Reporte descargado.";
    });
  }
}
