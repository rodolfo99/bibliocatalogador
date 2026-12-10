import { ReportsComponent } from "../shared/reports";
import { OperationsComponent } from "../shared/operations";
import { Component, OnInit } from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { Panel, emptyPage, today } from "../shared/api";
import { PagebarComponent, NoticeComponent } from "../shared/widgets";
@Component({
  standalone: true,
  imports: [
    ReportsComponent,
    OperationsComponent,
    CommonModule,
    FormsModule,
    PagebarComponent,
    NoticeComponent,
  ],
  templateUrl: "./servicios.html",
})
export class ServicesComponent extends Panel implements OnInit {
  entries = emptyPage();
  libraries: any[] = [];
  summary: any[] = [];
  from = today().slice(0, 8) + "01";
  to = today();
  form: any = {
    libraryId: "",
    kind: "VISIT",
    quantity: 1,
    serviceOn: today(),
    notes: "",
  };
  ngOnInit() {
    this.run(async () => {
      this.libraries = await this.api.get("/reference/libraries");
      this.form.libraryId = this.libraries[0]?.id || "";
      this.entries = await this.api.get("/services/entries");
      this.summary = await this.api.get("/services/summary", {
        from: this.from,
        to: this.to,
      });
    });
  }
  load(page = 0) {
    this.run(async () => {
      this.entries = await this.api.get("/services/entries", { page });
    });
  }
  save() {
    this.run(async () => {
      await this.api.post("/services/entries", this.form);
      this.entries = await this.api.get("/services/entries");
      this.summary = await this.api.get("/services/summary", {
        from: this.from,
        to: this.to,
      });
      this.form.notes = "";
      this.form.quantity = 1;
      this.message = "Servicio registrado.";
    });
  }
  report() {
    this.run(async () => {
      this.summary = await this.api.get("/services/summary", {
        from: this.from,
        to: this.to,
      });
    });
  }
  label(s: string) {
    return (
      (
        {
          VISIT: "Visitas",
          REFERENCE: "Referencia",
          COMPUTER: "Uso de equipos",
          ROOM: "Uso de salas",
        } as Record<string, string>
      )[s] || s
    );
  }
}
