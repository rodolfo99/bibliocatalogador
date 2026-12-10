import { Component, Input, OnInit } from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { Panel } from "./api";
import { LookupComponent, NoticeComponent } from "./widgets";
import { OPERATIONS, Operation, Field } from "./operations-config";
@Component({
  selector: "bf-operations",
  standalone: true,
  imports: [CommonModule, FormsModule, LookupComponent, NoticeComponent],
  template: ` <section class="v2-operations">
    <div class="eyebrow">GESTIÓN AMPLIADA</div>
    <h2>Procesos y herramientas</h2>
    <label class="operation-selector"
      >Seleccionar proceso<select
        [(ngModel)]="selectedId"
        (ngModelChange)="select()"
      >
        <option value="">Seleccione una herramienta…</option>
        @for (s of sections; track s.id) {
          <option [value]="s.id">{{ s.name }}</option>
        }
      </select></label
    >
    @if (current) {
      <div class="card">
        <div class="toolbar">
          <div>
            <h3>{{ current.name }}</h3>
            <p class="section-note">
              {{
                current.help || "Complete los datos y registre la operación."
              }}
            </p>
          </div>
          <button class="ghost small" (click)="load()" [disabled]="busy">
            Actualizar
          </button>
        </div>
        <bf-notice [error]="error" [message]="message" />
        @if (current.fields) {
          <form (ngSubmit)="submit()">
            <div class="form-grid">
              @for (f of current.fields; track f.key) {
                @if (f.type === "lookup") {
                  <bf-lookup
                    [path]="f.path!"
                    [label]="f.label"
                    (picked)="form[f.key] = $event?.id || null"
                  />
                } @else {
                  <label
                    >{{ f.label }}
                    @switch (f.type) {
                      @case ("select") {
                        <select
                          [name]="f.key"
                          [attr.name]="f.key"
                          [attr.aria-label]="f.label"
                          [(ngModel)]="form[f.key]"
                          [required]="!!f.required"
                        >
                          <option [ngValue]="null">Seleccionar…</option>
                          @for (o of options[f.key] || []; track o.value) {
                            <option [ngValue]="o.value">{{ o.label }}</option>
                          }
                        </select>
                      }
                      @case ("textarea") {
                        @if (f.key === "file") {
                          <input
                            type="file"
                            [name]="f.key"
                            [attr.name]="f.key"
                            [attr.aria-label]="f.label"
                            (change)="pick($event)"
                          />
                        } @else {
                          <textarea
                            [name]="f.key"
                            [attr.name]="f.key"
                            [attr.aria-label]="f.label"
                            [(ngModel)]="form[f.key]"
                            [required]="!!f.required"
                            rows="3"
                            [maxlength]="f.max || 20000"
                          ></textarea>
                        }
                      }
                      @case ("lines") {
                        <textarea
                          [name]="f.key"
                          [attr.name]="f.key"
                          [attr.aria-label]="f.label"
                          [(ngModel)]="form[f.key]"
                          [required]="!!f.required"
                          rows="3"
                          placeholder="Un código por línea"
                        ></textarea>
                      }
                      @case ("checkbox") {
                        <input
                          type="checkbox"
                          [name]="f.key"
                          [attr.name]="f.key"
                          [attr.aria-label]="f.label"
                          [(ngModel)]="form[f.key]"
                        />
                      }
                      @default {
                        <input
                          [type]="f.type || 'text'"
                          [name]="f.key"
                          [attr.name]="f.key"
                          [attr.aria-label]="f.label"
                          [(ngModel)]="form[f.key]"
                          [required]="!!f.required"
                          [min]="f.min ?? null"
                          [max]="f.limit ?? null"
                          [step]="f.step || 'any'"
                          [maxlength]="f.max || 1000"
                        />
                      }
                    }
                  </label>
                }
              }
            </div>
            <div class="actions">
              <button [disabled]="busy">
                {{ current.submit || "Guardar registro" }}
              </button>
            </div>
          </form>
        }
        @if (rows.length) {
          <div class="table-scroll">
            <table>
              <thead>
                <tr>
                  @for (c of columns; track c) {
                    <th>{{ label(c) }}</th>
                  }
                  @if (current.actions?.length) {
                    <th>Acciones</th>
                  }
                </tr>
              </thead>
              <tbody>
                @for (row of rows; track $index) {
                  <tr>
                    @for (c of columns; track c) {
                      <td>{{ display(row[c]) }}</td>
                    }
                    @if (current.actions?.length) {
                      <td>
                        <div class="row-actions">
                          @for (a of current.actions; track a.label) {
                            <button
                              class="small ghost"
                              type="button"
                              [disabled]="busy"
                              (click)="action(a, row)"
                            >
                              {{ a.label }}
                            </button>
                          }
                        </div>
                      </td>
                    }
                  </tr>
                }
              </tbody>
            </table>
          </div>
        } @else if (current.list) {
          <p class="empty">Aún no hay registros para este proceso.</p>
        }
      </div>
    }
  </section>`,
})
export class OperationsComponent extends Panel implements OnInit {
  @Input() module = "";
  sections: Operation[] = [];
  selectedId = "";
  current: Operation | null = null;
  form: any = {};
  rows: any[] = [];
  columns: string[] = [];
  options: Record<string, any[]> = {};
  file: File | null = null;
  ngOnInit() {
    this.sections = OPERATIONS[this.module] || [];
  }
  select() {
    this.current = this.sections.find((x) => x.id === this.selectedId) || null;
    this.form = {};
    this.rows = [];
    this.columns = [];
    this.options = {};
    this.error = "";
    this.message = "";
    this.file = null;
    if (!this.current) return;
    for (const f of this.current.fields || []) {
      this.form[f.key] =
        f.default ??
        (f.type === "checkbox"
          ? true
          : f.type === "select" || f.type === "lookup"
            ? null
            : "");
      if (f.values)
        this.options[f.key] = f.values.map((x) =>
          typeof x === "string" ? { value: x, label: this.label(x) } : x,
        );
    }
    this.run(async () => {
      for (const f of this.current!.fields || []) {
        if (f.type === "select" && f.path) {
          const r = await this.api.get(f.path);
          this.options[f.key] = (Array.isArray(r) ? r : r.items || []).map(
            (x: any) => ({
              value: x[f.valueKey || "id"],
              label:
                (x.barcode ? x.barcode + " · " : "") +
                (x.name ||
                  x.title ||
                  x.label ||
                  x.reference ||
                  x.folio ||
                  x.username ||
                  x.id),
            }),
          );
        }
      }
      await this.refresh();
    });
  }
  async refresh() {
    if (this.current?.list) {
      const r = await this.api.get(this.current.list);
      this.rows = Array.isArray(r) ? r : r.items || [];
      this.columns =
        this.current.columns ||
        Object.keys(this.rows[0] || {})
          .filter(
            (k) => !["id", "photo", "filters", "searchVector"].includes(k),
          )
          .slice(0, 8);
    }
  }
  load() {
    this.run(() => this.refresh());
  }
  pick(e: Event) {
    this.file = (e.target as HTMLInputElement).files?.[0] || null;
  }
  submit() {
    this.run(async () => {
      const c = this.current!;
      let path = c.path;
      const body = { ...this.form };
      for (const f of c.fields || []) {
        if (f.type === "lines")
          body[f.key] = String(body[f.key])
            .split(/\r?\n/)
            .map((x) => x.trim())
            .filter(Boolean);
        if (f.type === "number" && body[f.key] !== "")
          body[f.key] = Number(body[f.key]);
        if (f.type === "datetime-local" && body[f.key])
          body[f.key] = new Date(body[f.key]).toISOString();
        if ((f.type === "select" || f.type === "lookup") && body[f.key] === "")
          body[f.key] = null;
        const mark = "{" + f.key + "}";
        if (path.includes(mark)) {
          if (!body[f.key]) throw new Error("Seleccione " + f.label);
          path = path.replace(mark, encodeURIComponent(body[f.key]));
          delete body[f.key];
        }
      }
      if (c.download) {
        const query = new URLSearchParams();
        for (const [k, v] of Object.entries(body))
          if (v !== null && v !== "")
            query.set(k, Array.isArray(v) ? v.join(",") : String(v));
        await this.api.download(
          path + (query.size ? "?" + query : ""),
          c.download,
        );
        this.message = "Documento descargado. Puede abrirlo e imprimirlo.";
        return;
      }
      let result: any;
      if (c.upload) {
        if (!this.file) {
          this.error = "Seleccione un archivo.";
          return;
        }
        const data = new FormData();
        data.append("file", this.file);
        result = await this.api.post(path, data);
      } else result = await this.api.post(path, body);
      await this.refresh();
      this.message =
        "Operación completada." +
        (result?.id ? " Folio: " + result.id : "") +
        (result?.imported
          ? " Registros importados: " +
            result.imported.length +
            ". Duplicados omitidos: " +
            result.skipped
          : "") +
        (result?.queued !== undefined
          ? " Avisos en cola: " + result.queued
          : "");
    });
  }
  action(a: any, row: any) {
    this.run(async () => {
      const path = a.path.replace("{id}", row.id);
      if (a.download) await this.api.download(path, a.download);
      else {
        await this.api.post(path, a.body || {});
        await this.refresh();
        this.message = "Operación completada.";
      }
    });
  }
  label(key: string) {
    return (
      LABELS[key] ||
      key
        .replace(/([A-Z])/g, " $1")
        .replace(/_/g, " ")
        .replace(/^./, (c) => c.toUpperCase())
    );
  }
  display(v: any) {
    if (v === null || v === undefined) return "—";
    if (typeof v === "boolean") return v ? "Sí" : "No";
    return typeof v === "object" ? JSON.stringify(v) : this.label(String(v));
  }
}
const LABELS: Record<string, string> = {
  kind: "Tipo",
  libraryName: "Biblioteca",
  fromStatus: "Estado anterior",
  toStatus: "Estado nuevo",
  origin: "Origen",
  destination: "Destino",
  actor: "Responsable",
  collectionId: "Colección",
  schoolId: "Escuela",
  patronId: "Lector",
  profileId: "Grupo",
  expectedStatus: "Estado esperado",
  label: "Número / volumen",
  issuedOn: "Emisión",
  issuedAt: "Expedición",
  sentAt: "Envío",
  delayed: "Retrasado",
  byteSize: "Bytes",
  completedAt: "Finalización",
  message: "Resultado",
  title: "Título",
  name: "Nombre",
  status: "Estado",
  quantity: "Cantidad",
  supplier: "Proveedor",
  received: "Recibidos",
  currency: "Moneda",
  amount: "Importe",
  committed: "Comprometido",
  allocated: "Asignado",
  unitPrice: "Precio unitario",
  department: "Escuela / área",
  startsOn: "Inicio",
  endsOn: "Fin",
  startsAt: "Inicio",
  endsAt: "Fin",
  fullName: "Lector",
  resource: "Recurso",
  assignee: "Analista",
  barcode: "Código",
  expectedOn: "Fecha esperada",
  receivedOn: "Recepción",
  reference: "Referencia",
  library: "Biblioteca",
  reason: "Motivo",
  createdAt: "Registro",
  loanDays: "Días de préstamo",
  maxLoans: "Límite de préstamos",
  maxRenewals: "Renovaciones",
  finePerDay: "Multa diaria",
  fine: "Multa",
  paid: "Pagado",
  credited: "Abonado",
  access: "Acceso",
  license: "Licencia",
  description: "Descripción",
  notes: "Notas",
  ACTIVE: "Activo",
  FINISHED: "Finalizado",
  RESERVED: "Reservado",
  CANCELLED: "Cancelado",
  REQUESTED: "Solicitado",
  ORDERED: "Pedido",
  PARTIAL: "Parcial",
  RECEIVED: "Recibido",
  ASSIGNED: "Asignado",
  CATALOGUED: "Catalogado",
  LABELED: "Etiquetado",
  DISPATCHED: "Enviado",
  OPEN: "Abierto",
  CLOSED: "Cerrado",
  SCHOOL: "Escuela",
  PROGRAM: "Carrera",
  COLLECTION: "Colección",
  PUBLISHER: "Editorial",
  DONOR: "Donante",
  BOOK: "Libro",
  SERIAL: "Revista",
  THESIS: "Tesis",
  MAP: "Mapa",
  AUDIO: "Audio",
  VIDEO: "Video",
  COMPUTER: "Computadora",
  OTHER: "Otro",
  ROOM: "Sala",
  EQUIPMENT: "Equipo",
  HOME: "Domicilio",
  INTERLIBRARY: "Interbibliotecario",
  PAYMENT: "Pago",
  CREDIT: "Nota de crédito",
  NEW: "Nuevo",
  REVIEWED: "Revisado",
  QUEUED: "En cola",
  SENT: "Enviado",
  FAILED: "Fallido",
};
