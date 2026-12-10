import {
  Component,
  Input,
  Output,
  EventEmitter,
  inject,
  OnInit,
} from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { Api, Page } from "./api";
@Component({
  selector: "bf-pagebar",
  standalone: true,
  imports: [CommonModule],
  template: ` <div class="pagebar">
    <span
      >{{ data.total }} registros · Página {{ data.page + 1 }} de
      {{ pages }}</span
    >
    <div>
      <button
        class="ghost"
        [disabled]="data.page === 0 || busy"
        (click)="change.emit(data.page - 1)"
      >
        Anterior</button
      ><button
        class="ghost"
        [disabled]="(data.page + 1) * data.size >= data.total || busy"
        (click)="change.emit(data.page + 1)"
      >
        Siguiente
      </button>
    </div>
  </div>`,
})
export class PagebarComponent {
  @Input({ required: true }) data!: Page;
  @Input() busy = false;
  @Output() change = new EventEmitter<number>();
  get pages() {
    return Math.max(1, Math.ceil(this.data.total / this.data.size));
  }
}
@Component({
  selector: "bf-notice",
  standalone: true,
  template: `@if (error) {
      <div class="notice error" role="alert">{{ error }}</div>
    }
    @if (message) {
      <div class="notice success" role="status">{{ message }}</div>
    }`,
})
export class NoticeComponent {
  @Input() error = "";
  @Input() message = "";
}
@Component({
  selector: "bf-lookup",
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: ` <div class="lookup">
    <label
      >{{ label }}
      <div class="inline">
        <input
          [(ngModel)]="q"
          [ngModelOptions]="{ standalone: true }"
          (keydown.enter)="$event.preventDefault(); search()"
          placeholder="Escriba para buscar"
        /><button
          type="button"
          class="ghost"
          (click)="search()"
          [disabled]="busy"
        >
          Buscar
        </button>
      </div></label
    >
    @if (rows.length) {
      <select
        [ngModel]="value"
        (ngModelChange)="choose($event)"
        [ngModelOptions]="{ standalone: true }"
      >
        <option value="">Seleccione un registro</option>
        @for (row of rows; track row.id) {
          <option [value]="row.id">
            {{ row.title || row.fullName || row.label }}
            {{ row.cardNumber || row.isbn || "" }}
          </option>
        }
      </select>
    }
    @if (selected) {
      <small class="selection">Seleccionado: {{ selected }}</small>
    }
    @if (error) {
      <small class="field-error">{{ error }}</small>
    }
  </div>`,
})
export class LookupComponent implements OnInit {
  api = inject(Api);
  @Input() path = "";
  @Input() label = "Seleccionar";
  @Input() value = "";
  @Output() picked = new EventEmitter<any>();
  rows: any[] = [];
  q = "";
  selected = "";
  error = "";
  busy = false;
  ngOnInit() {
    this.search();
  }
  async search() {
    this.busy = true;
    this.error = "";
    try {
      const p = await this.api.get<Page>(this.path, { q: this.q, size: 50 });
      this.rows = p.items;
      if (!this.rows.length) this.error = "No hay coincidencias.";
      else if (p.total > 50)
        this.error = "Se muestran 50 resultados. Especifique más la búsqueda.";
    } catch (e: any) {
      this.error = e.error?.detail || "No se pudo consultar.";
    } finally {
      this.busy = false;
    }
  }
  choose(id: string) {
    this.value = id;
    const row = this.rows.find((r) => r.id === id);
    this.selected = row?.title || row?.fullName || row?.label || "";
    this.picked.emit(row || null);
  }
}
