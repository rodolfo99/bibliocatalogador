import { Component, OnInit, inject } from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { Panel, Session, emptyPage } from "../shared/api";
import {
  NoticeComponent,
  PagebarComponent,
  LookupComponent,
} from "../shared/widgets";
@Component({
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    NoticeComponent,
    PagebarComponent,
    LookupComponent,
  ],
  templateUrl: "./repositorio.html",
})
export class RepositoryComponent extends Panel implements OnInit {
  session = inject(Session);
  deposits = emptyPage();
  collections: any[] = [];
  users: any[] = [];
  members: any[] = [];
  q = "";
  detail: any = null;
  editing = false;
  form: any = {};
  tab = "deposits";
  newCollection = { name: "", description: "" };
  member: any = { collectionId: "", userId: "", permission: "READ" };
  file: File | null = null;
  comment = "";
  get admin() {
    return this.session.allowed("ADMIN");
  }
  ngOnInit() {
    this.run(async () => {
      this.collections = await this.api.get("/repository/collections");
      await this.refresh();
      if (this.admin) this.users = await this.api.get("/admin/users");
    });
  }
  async refresh(page = 0) {
    this.deposits = await this.api.get("/repository/deposits", {
      q: this.q,
      page,
    });
  }
  load(page = 0) {
    this.run(() => this.refresh(page));
  }
  open(id: string) {
    this.run(async () => {
      this.detail = await this.api.get("/repository/deposits/" + id);
      this.editing = false;
      this.comment = "";
      this.file = null;
    });
  }
  create() {
    this.detail = null;
    this.form = {
      collectionId: this.collections[0]?.id || null,
      workId: null,
      title: "",
      creator: "",
      description: "",
      language: "spa",
      keywords: "",
      license: "",
      access: "RESTRICTED",
      embargoUntil: null,
      version: 0,
    };
    this.editing = true;
  }
  edit() {
    this.form = { ...this.detail };
    this.editing = true;
  }
  save() {
    this.run(async () => {
      this.detail = this.detail
        ? await this.api.put(
            "/repository/deposits/" + this.detail.id,
            this.form,
          )
        : await this.api.post("/repository/deposits", this.form);
      this.editing = false;
      await this.refresh();
      this.message = "Depósito guardado. Puede cargar una versión del archivo.";
    });
  }
  pick(event: Event) {
    this.file = (event.target as HTMLInputElement).files?.[0] || null;
  }
  upload() {
    this.run(async () => {
      if (!this.file) {
        this.error = "Seleccione un archivo.";
        return;
      }
      const form = new FormData();
      form.append("file", this.file);
      await this.api.post(
        "/repository/deposits/" + this.detail.id + "/files",
        form,
      );
      this.detail = await this.api.get(
        "/repository/deposits/" + this.detail.id,
      );
      this.file = null;
      await this.refresh();
      this.message = "Nueva versión guardada y huella SHA-256 calculada.";
    });
  }
  transition(action: string) {
    this.run(async () => {
      this.detail = await this.api.post(
        "/repository/deposits/" + this.detail.id + "/transition",
        { action, comment: this.comment },
      );
      this.comment = "";
      await this.refresh();
      this.message = "Estado actualizado.";
    });
  }
  download(f: any) {
    this.run(() => this.api.download("/repository/files/" + f.id, f.filename));
  }
  addCollection() {
    this.run(async () => {
      const r = await this.api.post(
        "/repository/collections",
        this.newCollection,
      );
      this.collections = await this.api.get("/repository/collections");
      this.member.collectionId = r.id;
      this.newCollection = { name: "", description: "" };
      this.message =
        "Colección creada. Asigne permisos a las personas que la usarán.";
    });
  }
  loadMembers() {
    this.run(async () => {
      this.members = this.member.collectionId
        ? await this.api.get(
            "/repository/collections/" + this.member.collectionId + "/members",
          )
        : [];
    });
  }
  saveMember() {
    this.run(async () => {
      await this.api.put(
        "/repository/collections/" + this.member.collectionId + "/members",
        { userId: this.member.userId, permission: this.member.permission },
      );
      this.members = await this.api.get(
        "/repository/collections/" + this.member.collectionId + "/members",
      );
      this.message =
        "Permisos actualizados. Se aplican en la siguiente solicitud al servidor.";
    });
  }
  state(s: string) {
    return (
      (
        {
          DRAFT: "Borrador",
          SUBMITTED: "En revisión",
          PUBLISHED: "Publicado",
          REJECTED: "Requiere cambios",
          WITHDRAWN: "Retirado",
          PUBLIC: "Público",
          RESTRICTED: "Restringido",
          EMBARGO: "Embargo",
          READ: "Lectura",
          DEPOSIT: "Depósito",
          REVIEW: "Revisión",
        } as Record<string, string>
      )[s] || s
    );
  }
  eventName(action: string) {
    return (
      (
        {
          CREATED: "Depósito creado",
          METADATA_UPDATED: "Metadatos actualizados",
          FILE_UPLOADED: "Archivo cargado",
          SUBMIT: "Enviado a revisión",
          PUBLISH: "Publicado",
          REJECT: "Cambios solicitados",
          WITHDRAW: "Publicación retirada",
          REOPEN: "Reabierto",
        } as Record<string, string>
      )[action] || action
    );
  }
  collectionName(id: string) {
    return this.collections.find((c) => c.id === id)?.name || "Colección";
  }
}
