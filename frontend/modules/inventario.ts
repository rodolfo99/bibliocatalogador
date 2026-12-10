import { ReportsComponent } from "../shared/reports";
import { OperationsComponent } from "../shared/operations";
import { Component, OnInit } from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { Panel, emptyPage } from "../shared/api";
import {
  PagebarComponent,
  NoticeComponent,
  LookupComponent,
} from "../shared/widgets";
@Component({
  standalone: true,
  imports: [
    ReportsComponent,
    OperationsComponent,
    CommonModule,
    FormsModule,
    PagebarComponent,
    NoticeComponent,
    LookupComponent,
  ],
  templateUrl: "./inventario.html",
})
export class InventoryComponent extends Panel implements OnInit {
  tab = "items";
  q = "";
  items = emptyPage();
  counts = emptyPage();
  entries = emptyPage();
  libraries: any[] = [];
  editing = false;
  editId = "";
  item: any = {
    instanceId: "",
    libraryId: "",
    barcode: "",
    shelfmark: "",
    status: "AVAILABLE",
    version: 0,
  };
  countName = "";
  countLibrary = "";
  current: any = null;
  barcode = "";
  ngOnInit() {
    this.run(async () => {
      this.libraries = await this.api.get("/reference/libraries");
      this.item.libraryId = this.libraries[0]?.id || "";
      this.countLibrary = this.item.libraryId;
      this.items = await this.api.get("/inventory/items");
    });
  }
  load(page = 0) {
    this.run(async () => {
      this.items = await this.api.get("/inventory/items", { q: this.q, page });
    });
  }
  stocktakes(page = 0) {
    this.run(async () => {
      this.counts = await this.api.get("/inventory/stocktakes", { page });
    });
  }
  newItem() {
    this.editId = "";
    this.item = {
      instanceId: "",
      libraryId: this.libraries[0]?.id || "",
      barcode: "",
      shelfmark: "",
      status: "AVAILABLE",
      version: 0,
    };
    this.editing = true;
  }
  edit(c: any) {
    this.item = { ...c };
    this.editId = c.id;
    this.editing = true;
  }
  save() {
    this.run(async () => {
      if (this.editId)
        await this.api.put("/inventory/items/" + this.editId, this.item);
      else {
        if (!this.item.instanceId) {
          this.error = "Seleccione una edición.";
          return;
        }
        await this.api.post("/inventory/items", this.item);
      }
      this.items = await this.api.get("/inventory/items", { q: this.q });
      this.editing = false;
      this.message = "Ejemplar guardado.";
    });
  }
  switchTab(tab: string) {
    this.tab = tab;
    if (tab === "counts") this.stocktakes();
  }
  start() {
    this.run(async () => {
      this.current = await this.api.post("/inventory/stocktakes", {
        libraryId: this.countLibrary,
        name: this.countName,
      });
      this.counts = await this.api.get("/inventory/stocktakes");
      this.entries = await this.api.get(
        "/inventory/stocktakes/" + this.current.id + "/entries",
      );
      this.countName = "";
      this.message =
        "Inventario abierto con una fotografía del acervo seleccionado.";
    });
  }
  open(id: string) {
    this.run(async () => {
      this.current = await this.api.get("/inventory/stocktakes/" + id);
      this.entries = await this.api.get(
        "/inventory/stocktakes/" + id + "/entries",
      );
    });
  }
  entryPage(page: number) {
    this.run(async () => {
      this.entries = await this.api.get(
        "/inventory/stocktakes/" + this.current.id + "/entries",
        { page },
      );
    });
  }
  scan(input: HTMLInputElement) {
    this.run(async () => {
      this.current = await this.api.post(
        "/inventory/stocktakes/" + this.current.id + "/scan",
        { barcode: this.barcode },
      );
      this.entries = await this.api.get(
        "/inventory/stocktakes/" + this.current.id + "/entries",
      );
      this.message = "Ejemplar registrado: " + this.barcode;
      this.barcode = "";
      input.focus();
    });
  }
  close() {
    if (!confirm("¿Cerrar este inventario? Ya no se admitirán lecturas."))
      return;
    this.run(async () => {
      this.current = await this.api.post(
        "/inventory/stocktakes/" + this.current.id + "/close",
      );
      this.counts = await this.api.get("/inventory/stocktakes");
      this.message =
        "Inventario cerrado. Los faltantes se conservan en el informe y no se dan de baja automáticamente.";
    });
  }
  label(s: string) {
    return (
      (
        {
          AVAILABLE: "Disponible",
          ON_LOAN: "Prestado",
          REPAIR: "Reparación",
          LOST: "Extraviado",
          WITHDRAWN: "Baja",
          SEEN: "Localizado",
          MISSING: "No localizado",
          JUSTIFIED_LOAN: "En préstamo al inicio",
        } as Record<string, string>
      )[s] || s
    );
  }
}
