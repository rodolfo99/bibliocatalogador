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
  templateUrl: "./adquisiciones.html",
})
export class AcquisitionsComponent extends Panel implements OnInit {
  orders = emptyPage();
  libraries: any[] = [];
  editing = false;
  form: any = {
    supplier: "",
    reference: "",
    libraryId: "",
    instanceId: "",
    quantity: 1,
    unitPrice: 0,
    currency: "MXN",
  };
  receiving: any = null;
  barcodes = "";
  shelfmark = "";
  ngOnInit() {
    this.run(async () => {
      this.orders = await this.api.get("/acquisitions/orders");
      this.libraries = await this.api.get("/reference/libraries");
      this.form.libraryId = this.libraries[0]?.id || "";
    });
  }
  load(page = 0) {
    this.run(async () => {
      this.orders = await this.api.get("/acquisitions/orders", { page });
    });
  }
  newOrder() {
    this.form = {
      supplier: "",
      reference: "",
      libraryId: this.libraries[0]?.id || "",
      instanceId: "",
      quantity: 1,
      unitPrice: 0,
      currency: "MXN",
    };
    this.editing = true;
  }
  save() {
    this.run(async () => {
      if (!this.form.instanceId) {
        this.error = "Seleccione una edición del catálogo.";
        return;
      }
      await this.api.post("/acquisitions/orders", this.form);
      this.orders = await this.api.get("/acquisitions/orders");
      this.editing = false;
      this.message = "Pedido registrado.";
    });
  }
  openReceipt(o: any) {
    this.receiving = o;
    this.barcodes = "";
    this.shelfmark = "";
  }
  receive() {
    this.run(async () => {
      const codes = this.barcodes
        .split(/\s*\n\s*/)
        .map((x) => x.trim())
        .filter(Boolean);
      if (!codes.length) {
        this.error = "Ingrese al menos un código.";
        return;
      }
      await this.api.post(
        "/acquisitions/orders/" + this.receiving.id + "/receive",
        { barcodes: codes, shelfmark: this.shelfmark },
      );
      this.orders = await this.api.get("/acquisitions/orders");
      this.receiving = null;
      this.message =
        "Recepción registrada y ejemplares incorporados al inventario.";
    });
  }
  cancel(id: string) {
    if (!confirm("¿Cancelar el pedido sin recepciones?")) return;
    this.run(async () => {
      await this.api.post("/acquisitions/orders/" + id + "/cancel");
      this.orders = await this.api.get("/acquisitions/orders");
      this.message = "Pedido cancelado.";
    });
  }
  status(s: string) {
    return (
      {
        ORDERED: "Pedido",
        PARTIAL: "Recepción parcial",
        RECEIVED: "Recibido",
        CANCELLED: "Cancelado",
      } as Record<string, string>
    )[s];
  }
}
