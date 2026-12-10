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
  templateUrl: "./prestamos.html",
})
export class LoansComponent extends Panel implements OnInit {
  tab = "loans";
  q = "";
  history = false;
  loans = emptyPage();
  patrons = emptyPage();
  reservations = emptyPage();
  patronQ = "";
  patronId = "";
  barcode = "";
  readerEditing = false;
  reader: any = this.blankReader();
  reservePatron = "";
  reserveWork = "";
  blankReader() {
    return {
      id: "",
      cardNumber: "",
      fullName: "",
      email: "",
      active: true,
      expiresOn: new Date(Date.now() + 365 * 86400000)
        .toISOString()
        .slice(0, 10),
      version: 0,
    };
  }
  ngOnInit() {
    this.load();
  }
  load(page = 0) {
    this.run(async () => {
      this.loans = await this.api.get("/circulation/loans", {
        q: this.q,
        history: this.history,
        page,
      });
    });
  }
  loadPatrons(page = 0) {
    this.run(async () => {
      this.patrons = await this.api.get("/circulation/patrons", {
        q: this.patronQ,
        page,
      });
    });
  }
  loadReservations(page = 0) {
    this.run(async () => {
      this.reservations = await this.api.get("/circulation/reservations", {
        page,
      });
    });
  }
  switchTab(tab: string) {
    this.tab = tab;
    if (tab === "patrons") this.loadPatrons();
    else if (tab === "reservations") this.loadReservations();
    else this.load();
  }
  checkout() {
    this.run(async () => {
      if (!this.patronId) {
        this.error = "Seleccione un lector.";
        return;
      }
      const result = await this.api.post("/circulation/loans", {
        patronId: this.patronId,
        barcode: this.barcode,
      });
      this.barcode = "";
      this.loans = await this.api.get("/circulation/loans", {
        q: this.q,
        history: this.history,
      });
      this.message =
        "Préstamo registrado. Fecha de devolución: " + result.dueOn;
    });
  }
  action(id: string, action: string) {
    if (
      action === "return" &&
      !confirm("¿Registrar la devolución del ejemplar?")
    )
      return;
    this.run(async () => {
      const r = await this.api.post("/circulation/loans/" + id + "/" + action);
      this.loans = await this.api.get("/circulation/loans", {
        q: this.q,
        history: this.history,
      });
      this.message =
        action === "return"
          ? "Devolución registrada. Multa: " + r.fine
          : "Renovado hasta " + r.dueOn;
    });
  }
  fine(id: string, resolution: string) {
    if (
      !confirm(
        resolution === "PAID"
          ? "¿Registrar la multa como pagada?"
          : "¿Condonar esta multa?",
      )
    )
      return;
    this.run(async () => {
      await this.api.post("/circulation/loans/" + id + "/fine", { resolution });
      this.loans = await this.api.get("/circulation/loans", {
        q: this.q,
        history: this.history,
      });
      this.message = "Resolución de multa registrada.";
    });
  }
  newReader() {
    this.reader = this.blankReader();
    this.readerEditing = true;
  }
  editReader(p: any) {
    this.reader = { ...p };
    this.readerEditing = true;
  }
  saveReader() {
    this.run(async () => {
      if (this.reader.id)
        await this.api.put(
          "/circulation/patrons/" + this.reader.id,
          this.reader,
        );
      else await this.api.post("/circulation/patrons", this.reader);
      this.patrons = await this.api.get("/circulation/patrons", {
        q: this.patronQ,
      });
      this.readerEditing = false;
      this.message = "Lector guardado.";
    });
  }
  reserve() {
    this.run(async () => {
      if (!this.reservePatron || !this.reserveWork) {
        this.error = "Seleccione lector y obra.";
        return;
      }
      await this.api.post("/circulation/reservations", {
        patronId: this.reservePatron,
        workId: this.reserveWork,
      });
      this.reservations = await this.api.get("/circulation/reservations");
      this.message = "Reserva incorporada a la fila de atención.";
    });
  }
  cancel(id: string) {
    if (!confirm("¿Cancelar esta reserva?")) return;
    this.run(async () => {
      await this.api.post("/circulation/reservations/" + id + "/cancel");
      this.reservations = await this.api.get("/circulation/reservations");
      this.message = "Reserva cancelada.";
    });
  }
}
