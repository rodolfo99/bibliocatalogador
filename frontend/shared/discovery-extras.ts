import { Component, OnInit, Output, EventEmitter } from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { Panel, emptyPage } from "./api";
import { NoticeComponent, PagebarComponent } from "./widgets";
@Component({
  selector: "bf-discovery-extras",
  standalone: true,
  imports: [CommonModule, FormsModule, NoticeComponent, PagebarComponent],
  template: `<section class="v2-operations">
    <div class="catalog-tabs">
      <button [class.ghost]="tab !== 'repository'" (click)="tab = 'repository'">
        Repositorio digital</button
      ><button
        [class.ghost]="tab !== 'browse'"
        (click)="tab = 'browse'; browse()"
      >
        Explorar temas y autores</button
      ><button [class.ghost]="tab !== 'library'" (click)="tab = 'library'">
        Nuestra biblioteca
      </button>
    </div>
    <bf-notice [error]="error" [message]="message" />
    @if (tab === "repository") {
      <div class="card">
        <h2>Publicaciones digitales</h2>
        <form class="inline" (ngSubmit)="search()">
          <input
            aria-label="Buscar en el repositorio"
            name="q"
            [(ngModel)]="q"
            placeholder="Título, autor o palabras clave"
          /><button [disabled]="busy">Buscar publicaciones</button>
        </form>
      </div>
      <div class="book-grid">
        @for (d of results.items; track d.id) {
          <article class="card">
            <span class="pill">{{ d.collection }}</span>
            <h3>{{ d.title }}</h3>
            <p>{{ d.creator }}</p>
            <p>{{ d.description }}</p>
            <small>{{ d.license }}</small>
            <p class="section-note">
              {{
                d.access === "PUBLIC"
                  ? "Acceso público"
                  : d.access === "EMBARGO"
                    ? "Disponible a partir de " + d.embargoUntil
                    : "Archivo de acceso restringido"
              }}
            </p>
            @if (
              d.access === "PUBLIC" ||
              (d.access === "EMBARGO" && d.embargoUntil <= today)
            ) {
              <button class="ghost" (click)="download(d)">
                Descargar archivo
              </button>
            } @else {
              <p>Consulte al personal de biblioteca para solicitar acceso.</p>
            }
          </article>
        } @empty {
          <div class="card empty">No hay publicaciones para esta búsqueda.</div>
        }
      </div>
      <bf-pagebar [data]="results" [busy]="busy" (change)="search($event)" />
    }
    @if (tab === "browse") {
      <div class="card">
        <h2>Exploración temática</h2>
        <form class="form-grid" (ngSubmit)="browse()">
          <label
            >Explorar<select name="kind" [(ngModel)]="kind">
              <option value="TOPIC">Temas</option>
              <option value="PERSON">Autores</option>
              <option value="ORGANIZATION">Instituciones</option>
            </select></label
          ><label
            >Inicial o prefijo<input
              name="prefix"
              [(ngModel)]="prefix"
              maxlength="100" /></label
          ><button [disabled]="busy">Explorar</button>
        </form>
        <div class="chips">
          @for (a of authorities; track a.id) {
            <button
              class="ghost small"
              (click)="picked.emit({ kind, label: a.label })"
            >
              {{ a.label }}
            </button>
          }
        </div>
      </div>
    }
    @if (tab === "library") {
      @for (p of pages; track p.section) {
        <article class="card">
          <h2>{{ p.title }}</h2>
          <p class="preserve-lines">{{ p.body }}</p>
        </article>
      }
      <form class="card" (ngSubmit)="suggest()">
        <h2>Quejas y sugerencias</h2>
        <label
          >Su mensaje<textarea
            name="body"
            [(ngModel)]="body"
            required
            maxlength="2000"
          ></textarea></label
        ><label
          >Correo de contacto (opcional)<input
            name="email"
            type="email"
            [(ngModel)]="email"
            maxlength="200" /></label
        ><button [disabled]="busy">Enviar a la biblioteca</button>
      </form>
    }
  </section>`,
})
export class DiscoveryExtrasComponent extends Panel implements OnInit {
  @Output() picked = new EventEmitter<{ kind: string; label: string }>();
  tab = "repository";
  q = "";
  results = emptyPage();
  pages: any[] = [];
  authorities: any[] = [];
  kind = "TOPIC";
  prefix = "";
  body = "";
  email = "";
  today = new Date().toISOString().slice(0, 10);
  ngOnInit() {
    this.run(async () => {
      this.pages = await this.api.get("/public/pages");
      this.results = await this.api.get("/public/repository");
    });
  }
  search(page = 0) {
    this.run(async () => {
      this.results = await this.api.get("/public/repository", {
        q: this.q,
        page,
      });
    });
  }
  browse() {
    this.run(async () => {
      this.authorities = await this.api.get("/public/browse", {
        kind: this.kind,
        prefix: this.prefix,
      });
    });
  }
  suggest() {
    this.run(async () => {
      await this.api.post("/public/suggestions", {
        body: this.body,
        email: this.email,
      });
      this.body = "";
      this.email = "";
      this.message = "Su mensaje fue registrado.";
    });
  }
  download(d: any) {
    this.run(() =>
      this.api.download(
        "/public/repository/files/" + d.publishedFileId,
        "documento-" + d.id,
      ),
    );
  }
}
