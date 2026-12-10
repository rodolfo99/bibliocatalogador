import { Component, OnInit } from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { Panel } from "./api";
import { NoticeComponent } from "./widgets";
@Component({
  selector: "bf-reports",
  standalone: true,
  imports: [CommonModule, FormsModule, NoticeComponent],
  template: `<section class="v2-operations">
    <div class="eyebrow">REPORTES</div>
    <h2>Información para decidir</h2>
    <bf-notice [error]="error" [message]="message" />
    <div class="card">
      <div class="form-grid">
        <label
          >Reporte<select [(ngModel)]="key" (ngModelChange)="load()">
            <option value="">Seleccionar…</option>
            @for (d of datasets; track d.id) {
              <option [value]="d.id">{{ d.name }}</option>
            }
          </select></label
        ><label
          >Filtrar filas<input
            [(ngModel)]="q"
            placeholder="Texto o fecha presente en el reporte"
        /></label>
      </div>
      @if (key) {
        <div class="actions">
          <button (click)="load()" [disabled]="busy">Consultar</button
          ><button class="ghost" (click)="download('csv')">Exportar CSV</button
          ><button class="ghost" (click)="download('html')">
            Documento para imprimir
          </button>
        </div>
        <div class="inline">
          <label>Nombre de vista<input [(ngModel)]="viewName" /></label
          ><button class="ghost" [disabled]="!viewName.trim()" (click)="save()">
            Guardar vista
          </button>
        </div>
        <p class="section-note">
          Seleccione las columnas que desea incluir. El filtro se aplica al
          contenido de las filas.
        </p>
        <div class="inline">
          @for (c of columns; track c) {
            <label
              ><input
                type="checkbox"
                [checked]="selected.includes(c)"
                (change)="toggle(c)"
              />{{ label(c) }}</label
            >
          }
        </div>
        <div class="table-scroll">
          <table>
            <thead>
              <tr>
                @for (c of selected; track c) {
                  <th>{{ label(c) }}</th>
                }
              </tr>
            </thead>
            <tbody>
              @for (r of rows.slice(0, 200); track $index) {
                <tr>
                  @for (c of selected; track c) {
                    <td>{{ r[c] ?? "—" }}</td>
                  }
                </tr>
              }
            </tbody>
          </table>
        </div>
        <p class="section-note">
          {{ rows.length }} filas. Vista previa de las primeras 200; la
          exportación incluye todas.
        </p>
      }
      @if (views.length) {
        <label
          >Vistas guardadas<select
            (change)="restore($any($event.target).value)"
          >
            <option value="">Seleccionar…</option>
            @for (v of views; track v.id) {
              <option [value]="v.id">{{ v.name }}</option>
            }
          </select></label
        >
      }
    </div>
  </section>`,
})
export class ReportsComponent extends Panel implements OnInit {
  datasets: any[] = [];
  rows: any[] = [];
  columns: string[] = [];
  selected: string[] = [];
  views: any[] = [];
  key = "";
  q = "";
  viewName = "";
  ngOnInit() {
    this.run(async () => {
      this.datasets = await this.api.get("/reports");
      this.views = await this.api.get("/reports/saved/views");
    });
  }
  load() {
    this.run(async () => {
      if (!this.key) return;
      this.rows = await this.api.get("/reports/" + this.key, { q: this.q });
      this.columns = Object.keys(this.rows[0] || {});
      this.selected = [...this.columns];
    });
  }
  toggle(c: string) {
    this.selected = this.selected.includes(c)
      ? this.selected.filter((x) => x !== c)
      : [...this.selected, c];
  }
  download(format: string) {
    this.run(() =>
      this.api.download(
        "/reports/" +
          this.key +
          "/export?" +
          new URLSearchParams({
            format,
            q: this.q,
            columns: this.selected.join(","),
          }),
        "reporte." + format,
      ),
    );
  }
  save() {
    this.run(async () => {
      await this.api.post("/reports/saved/views", {
        name: this.viewName,
        dataset: this.key,
        columnsCsv: this.selected.join(","),
      });
      this.views = await this.api.get("/reports/saved/views");
      this.message = "Vista guardada.";
    });
  }
  restore(id: string) {
    this.run(async () => {
      const v = this.views.find((x) => x.id === id);
      if (!v) return;
      this.key = v.dataset;
      this.rows = await this.api.get("/reports/" + this.key);
      this.columns = Object.keys(this.rows[0] || {});
      this.selected = v.columnsCsv ? v.columnsCsv.split(",") : this.columns;
    });
  }
  label(s: string) {
    return s.replace(/([A-Z])/g, " $1").replace(/^./, (c) => c.toUpperCase());
  }
}
