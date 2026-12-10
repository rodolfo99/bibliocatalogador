import { DiscoveryExtrasComponent } from "../shared/discovery-extras";
import { Component, OnInit } from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { Panel, Page, emptyPage } from "../shared/api";
import { PagebarComponent, NoticeComponent } from "../shared/widgets";
@Component({
  standalone: true,
  imports: [
    DiscoveryExtrasComponent,
    CommonModule,
    FormsModule,
    PagebarComponent,
    NoticeComponent,
  ],
  templateUrl: "./consultas.html",
})
export class SearchComponent extends Panel implements OnInit {
  facets: any = { libraries: [], materials: [] };
  material = "";
  libraryId = "";
  publisher = "";
  related: any[] = [];
  citationStyle = "APA";
  q = "";
  author = "";
  isbn = "";
  subject = "";
  language = "";
  available = false;
  results = emptyPage();
  detail: any = null;
  advanced = false;
  ngOnInit() {
    const id = new URL(location.href).searchParams.get("obra");
    if (id && /^[0-9a-f-]{36}$/i.test(id)) this.open(id);
    else this.search();
    this.api
      .get("/public/facets")
      .then((r) => (this.facets = r))
      .catch(() => {});
  }
  search(page = 0) {
    this.run(async () => {
      this.detail = null;
      this.results = await this.api.get<Page>("/public/catalog", {
        q: this.q,
        author: this.author,
        isbn: this.isbn,
        subject: this.subject,
        language: this.language,
        available: this.available,
        material: this.material,
        publisher: this.publisher,
        ...(this.libraryId ? { libraryId: this.libraryId } : {}),
        page,
      });
    });
  }
  open(id: string) {
    this.run(async () => {
      this.detail = await this.api.get("/public/catalog/" + id);
      this.related = await this.api.get("/public/catalog/" + id + "/related");
    });
  }
  thematic(e: { kind: string; label: string }) {
    this.subject = e.kind === "TOPIC" ? e.label : "";
    this.author = e.kind === "TOPIC" ? "" : e.label;
    this.q = "";
    this.search();
    window.scrollTo({ top: 0, behavior: "smooth" });
  }
  permalink(id: string) {
    const u = new URL(location.href);
    u.search = "";
    u.hash = "";
    u.searchParams.set("obra", id);
    return u.toString();
  }
  citation() {
    const d = this.detail;
    if (!d) return "";
    const a =
      d.contributions.map((x: any) => x.label).join("; ") ||
      "Autor no indicado";
    const i = d.instances[0] || {};
    const y = i.publicationYear || "s. f.";
    const p = i.publisher || "";
    if (this.citationStyle === "MLA") return `${a}. ${d.title}. ${p}, ${y}.`;
    if (this.citationStyle === "Chicago")
      return `${a}. ${d.title}. ${i.publicationPlace || ""}: ${p}, ${y}.`;
    if (this.citationStyle === "Harvard")
      return `${a} (${y}) ${d.title}. ${i.publicationPlace || ""}: ${p}.`;
    return `${a} (${y}). ${d.title}. ${p}.`;
  }
  exportCitation() {
    const b = new Blob([this.citation()], { type: "text/plain;charset=utf-8" });
    const u = URL.createObjectURL(b);
    const a = document.createElement("a");
    a.href = u;
    a.download = "cita.txt";
    a.click();
    setTimeout(() => URL.revokeObjectURL(u), 1000);
  }
  rdf() {
    this.run(async () => {
      await this.api.download(
        "/public/resources/works/" + this.detail.id,
        "obra-" + this.detail.id + ".ttl",
      );
    });
  }
}
