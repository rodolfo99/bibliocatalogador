import {
  AfterViewInit,
  Component,
  ElementRef,
  EventEmitter,
  HostListener,
  Input,
  Output,
  ViewChild,
} from "@angular/core";
import { FormsModule } from "@angular/forms";
import { Panel } from "../shared/api";
import { NoticeComponent } from "../shared/widgets";

interface Subfield {
  code: string;
  value: string;
}
interface Field {
  tag: string;
  value?: string | null;
  ind1?: string | null;
  ind2?: string | null;
  subfields?: Subfield[] | null;
}
interface Document {
  leader: string;
  fields: Field[];
}
interface View {
  version: string;
  instanceId: string | null;
  record: Document;
}
const names: Record<string, string> = {
  "001": "Número de control",
  "003": "Agencia de control",
  "005": "Última transacción",
  "006": "Características adicionales",
  "007": "Descripción física codificada",
  "008": "Datos de longitud fija",
  "020": "ISBN",
  "022": "ISSN",
  "040": "Fuente de catalogación",
  "041": "Idioma",
  "050": "Clasificación LC",
  "082": "Clasificación Dewey",
  "084": "Otra clasificación",
  "100": "Autor personal",
  "110": "Autor corporativo",
  "130": "Título uniforme",
  "240": "Título uniforme de la obra",
  "245": "Mención de título",
  "246": "Variante del título",
  "250": "Edición",
  "260": "Publicación",
  "264": "Producción y publicación",
  "300": "Descripción física",
  "490": "Serie",
  "500": "Nota general",
  "520": "Resumen",
  "600": "Materia personal",
  "650": "Materia temática",
  "651": "Materia geográfica",
  "700": "Autor secundario",
  "710": "Entidad secundaria",
  "856": "Acceso electrónico",
};

@Component({
  selector: "bf-marc-editor",
  standalone: true,
  imports: [FormsModule, NoticeComponent],
  templateUrl: "./marc-editor.html",
  styleUrl: "./marc-editor.css",
})
export class MarcEditorComponent extends Panel implements AfterViewInit {
  @Input({ required: true }) workId!: string;
  @Input({ required: true }) title!: string;
  @Output() closed = new EventEmitter<boolean>();
  @ViewChild("dialog") dialog!: ElementRef<HTMLDialogElement>;
  @ViewChild("fieldList") fieldList?: ElementRef<HTMLElement>;
  view: View | null = null;
  original = "";
  changedOnServer = false;
  tag = "650";
  preview = false;
  names = names;
  tags = Object.keys(names).sort();
  get path() {
    return "/catalog/exchange/" + this.workId;
  }
  get dirty() {
    return !!this.view && JSON.stringify(this.view.record) !== this.original;
  }

  ngAfterViewInit() {
    this.dialog.nativeElement.showModal();
    this.load();
  }
  @HostListener("window:beforeunload", ["$event"])
  protect(e: BeforeUnloadEvent) {
    if (this.dirty) e.preventDefault();
  }

  accept(view: View) {
    this.view = view;
    this.original = JSON.stringify(view.record);
  }
  load() {
    if (
      this.dirty &&
      !window.confirm(
        "¿Descartar los cambios locales y cargar la ficha guardada?",
      )
    )
      return;
    this.run(async () =>
      this.accept(await this.api.get<View>(this.path + "/record")),
    );
  }
  @HostListener("window:keydown", ["$event"])
  shortcut(e: KeyboardEvent) {
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "s") {
      e.preventDefault();
      this.save();
    }
  }
  retag(f: Field, input: HTMLInputElement) {
    const tag = input.value.trim();
    if (tag === f.tag) return;
    const fields = this.view?.record.fields || [];
    const valid =
      /^(?!000)[0-9]{3}$/.test(tag) &&
      tag.startsWith("00") === f.tag.startsWith("00");
    const unique =
      ["001", "003", "005", "008", "245"].includes(tag) &&
      fields.some((row) => row.tag === tag);
    if (!valid || unique) {
      this.error = unique
        ? "La etiqueta ya existe y no admite repetición."
        : "Use una etiqueta del mismo tipo (control o datos).";
      input.value = f.tag;
      return;
    }
    f.tag = tag;
    if (tag === "001") fields.unshift(...fields.splice(fields.indexOf(f), 1));
    this.error = "";
  }
  close() {
    if (
      this.busy ||
      (this.dirty && !window.confirm("¿Salir sin guardar los cambios MARC?"))
    )
      return;
    this.dialog.nativeElement.close();
    this.closed.emit(this.changedOnServer);
  }
  add() {
    if (!this.view) return;
    if (!/^(?!000)[0-9]{3}$/.test(this.tag)) {
      this.error = "Use una etiqueta de tres cifras entre 001 y 999.";
      return;
    }
    const control = this.tag.startsWith("00");
    const f: Field = control
      ? {
          tag: this.tag,
          value:
            this.tag === "008"
              ? " ".repeat(40)
              : this.tag === "006"
                ? " ".repeat(18)
                : "",
        }
      : {
          tag: this.tag,
          ind1: " ",
          ind2: " ",
          subfields: [{ code: this.tag === "856" ? "u" : "a", value: "" }],
        };
    const fields = this.view.record.fields;
    const index =
      this.tag === "001"
        ? 0
        : fields.findIndex(
            (x) => x.tag > this.tag && (control || !x.tag.startsWith("00")),
          );
    const at = index < 0 ? fields.length : index;
    fields.splice(at, 0, f);
    this.error = "";
    this.preview = false;
    setTimeout(() =>
      this.fieldList?.nativeElement
        .querySelectorAll<HTMLElement>("fieldset")
        [at]?.querySelector<HTMLInputElement>("input")
        ?.focus(),
    );
  }
  duplicate<T>(rows: T[], i: number) {
    rows.splice(i + 1, 0, structuredClone(rows[i]));
  }
  move<T>(rows: T[], i: number, step: number) {
    const dest = i + step;
    if (dest >= 0 && dest < rows.length)
      rows.splice(dest, 0, rows.splice(i, 1)[0]);
  }
  canMove(fields: Field[], i: number, step: number) {
    const a = fields[i],
      b = fields[i + step];
    return (
      !!b &&
      a.tag !== "001" &&
      b.tag !== "001" &&
      a.tag.startsWith("00") === b.tag.startsWith("00")
    );
  }
  remove<T>(rows: T[], i: number, what: string) {
    if (window.confirm("¿Quitar " + what + " del borrador?")) rows.splice(i, 1);
  }
  previewLine(f: Field) {
    return f.tag.startsWith("00")
      ? f.value
      : (f.ind1 || " ").replace(" ", "#") +
          (f.ind2 || " ").replace(" ", "#") +
          "  " +
          (f.subfields || [])
            .map((s) => "$" + s.code + " " + s.value)
            .join(" ");
  }
  save() {
    if (!this.view || !this.dirty) return;
    const draft = this.view;
    this.run(async () => {
      this.accept(
        await this.api.put<View>(this.path + "/record", {
          version: draft.version,
          record: draft.record,
        }),
      );
      this.changedOnServer = true;
      this.message = "Registro MARC guardado.";
    });
  }
  download(format: string) {
    this.run(() =>
      this.api.download(
        this.path + "?format=" + format,
        "registro-" + this.workId + (format === "xml" ? ".xml" : ".mrc"),
      ),
    );
  }
}
