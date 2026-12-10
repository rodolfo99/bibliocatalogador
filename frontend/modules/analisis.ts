import { MarcEditorComponent } from "./marc-editor";
import { ReportsComponent } from "../shared/reports";
import { OperationsComponent } from "../shared/operations";
import { Component, OnInit } from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule, NgForm } from "@angular/forms";
import { Panel, Page, emptyPage } from "../shared/api";
import {
  PagebarComponent,
  NoticeComponent,
  LookupComponent,
} from "../shared/widgets";
@Component({
  standalone: true,
  imports: [
    MarcEditorComponent,
    ReportsComponent,
    OperationsComponent,
    CommonModule,
    FormsModule,
    PagebarComponent,
    NoticeComponent,
    LookupComponent,
  ],
  templateUrl: "./analisis.html",
})
export class AnalysisComponent extends Panel implements OnInit {
  marcWork: { id: string; title: string } | null = null;
  finishMarc(changed: boolean) {
    this.marcWork = null;
    if (changed) this.load(this.works.page);
  }
  tab = "works";
  q = "";
  works = emptyPage();
  authorities = emptyPage();
  authorityQ = "";
  selected: any = null;
  editing = false;
  form = this.blank();
  authority: any = this.blankAuthority();
  edition: any = this.blankEdition();
  editionEditing = false;
  validation = "";
  rdfFormat = "turtle";
  graph = "";
  showGraph() {
    this.run(async () => {
      this.graph = await this.api.text(
        "/catalog/works/" + this.selected.id + "/rdf?format=" + this.rdfFormat,
      );
    });
  }
  exportEdition(id: string) {
    this.run(() =>
      this.api.download(
        "/catalog/exchange/" +
          this.selected.id +
          "?format=xml&instanceId=" +
          id,
        "edicion-" + id + ".xml",
      ),
    );
  }
  blank() {
    return {
      id: "",
      title: "",
      subtitle: "",
      language: "spa",
      summary: "",
      classification: "",
      classificationScheme: "DDC",
      status: "DRAFT",
      version: 0,
      contributions: [] as any[],
      subjects: [] as any[],
    };
  }
  blankAuthority() {
    return { id: "", label: "", kind: "PERSON", externalUri: "", version: 0 };
  }
  blankEdition() {
    return {
      id: "",
      workId: "",
      title: "",
      isbn: "",
      publisher: "",
      publicationPlace: "",
      publicationYear: 2026,
      edition: "",
      extent: "",
      responsibilityStatement: "",
      carrier: "volume",
      version: 0,
    };
  }
  ngOnInit() {
    this.load();
  }
  load(page = 0) {
    this.run(async () => {
      this.works = await this.api.get<Page>("/catalog/works", {
        q: this.q,
        page,
      });
    });
  }
  listAuthorities(page = 0) {
    this.run(async () => {
      this.authorities = await this.api.get<Page>("/catalog/authorities", {
        q: this.authorityQ,
        page,
      });
    });
  }
  switchTab(tab: string) {
    this.tab = tab;
    if (tab === "authorities") this.listAuthorities();
  }
  newWork() {
    this.form = this.blank();
    this.selected = null;
    this.editing = true;
    this.editionEditing = false;
    this.validation = "";
    this.graph = "";
  }
  edit(id: string) {
    this.run(async () => {
      const w = await this.api.get("/catalog/works/" + id);
      this.selected = w;
      this.form = {
        ...w,
        contributions: w.contributions.map((c: any) => ({ ...c })),
        subjects: w.subjects.map((s: any) => ({ ...s })),
      };
      this.editing = true;
      this.editionEditing = false;
      this.validation = "";
      this.graph = "";
    });
  }
  contribution(a: any) {
    if (!a) return;
    if (a.kind === "TOPIC") {
      this.error = "Un colaborador debe ser una persona u organización.";
      return;
    }
    if (!this.form.contributions.some((c) => c.authorityId === a.id))
      this.form.contributions.push({
        authorityId: a.id,
        label: a.label,
        role: "aut",
      });
  }
  subject(a: any) {
    if (a && !this.form.subjects.some((s) => s.id === a.id))
      this.form.subjects.push({ id: a.id, label: a.label });
  }
  save(formState: NgForm) {
    this.run(async () => {
      const body = {
        ...this.form,
        contributions: this.form.contributions.map((c) => ({
          authorityId: c.authorityId,
          role: c.role,
        })),
        subjects: this.form.subjects.map((s) => s.id),
      };
      const w = this.form.id
        ? await this.api.put("/catalog/works/" + this.form.id, body)
        : await this.api.post("/catalog/works", body);
      this.selected = w;
      this.form = { ...w };
      formState.form.markAsPristine();
      this.works = await this.api.get("/catalog/works", { q: this.q });
      this.graph = "";
      this.validation = "";
      this.message = "Obra guardada. Puede registrar sus ediciones.";
    });
  }
  newEdition() {
    this.edition = {
      ...this.blankEdition(),
      workId: this.selected.id,
      title: this.selected.title,
    };
    this.editionEditing = true;
  }
  editEdition(e: any) {
    this.edition = { ...e };
    this.editionEditing = true;
  }
  saveEdition() {
    this.run(async () => {
      if (this.edition.id)
        await this.api.put(
          "/catalog/instances/" + this.edition.id,
          this.edition,
        );
      else await this.api.post("/catalog/instances", this.edition);
      this.selected = await this.api.get("/catalog/works/" + this.selected.id);
      this.editionEditing = false;
      this.graph = "";
      this.validation = "";
      this.message = "Edición guardada.";
    });
  }
  setAuthority(a: any) {
    this.authority = { ...a };
  }
  saveAuthority() {
    this.run(async () => {
      if (this.authority.id)
        await this.api.put(
          "/catalog/authorities/" + this.authority.id,
          this.authority,
        );
      else await this.api.post("/catalog/authorities", this.authority);
      this.authority = this.blankAuthority();
      this.authorities = await this.api.get("/catalog/authorities", {
        q: this.authorityQ,
      });
      this.message = "Autoridad guardada.";
    });
  }
  export() {
    this.run(async () => {
      const ext =
        this.rdfFormat === "turtle"
          ? "ttl"
          : this.rdfFormat === "rdfxml"
            ? "rdf"
            : "jsonld";
      await this.api.download(
        "/catalog/works/" + this.selected.id + "/rdf?format=" + this.rdfFormat,
        "obra-" + this.selected.id + "." + ext,
      );
      this.message = "Exportación generada.";
    });
  }
  validate() {
    this.run(async () => {
      const result = await this.api.get(
        "/catalog/works/" + this.selected.id + "/validate",
      );
      this.validation = result.report;
      this.message = result.conforms
        ? "El registro cumple el perfil SHACL incluido."
        : "El registro presenta observaciones SHACL.";
    });
  }
}
