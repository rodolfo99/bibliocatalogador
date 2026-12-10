import { bootstrapApplication } from "@angular/platform-browser";
import { provideZoneChangeDetection } from "@angular/core";
import { provideHttpClient, withInterceptors } from "@angular/common/http";
import { provideRouter } from "@angular/router";
import { ShellComponent } from "../../../shared/shell";
import { MODULE, authInterceptor } from "../../../shared/api";
bootstrapApplication(ShellComponent, {
  providers: [
    provideZoneChangeDetection({ eventCoalescing: true }),
    provideHttpClient(withInterceptors([authInterceptor])),
    {
      provide: MODULE,
      useValue: {
        id: "servicios",
        title: "Servicios",
        role: "SERVICES",
        description: "Atención y uso de la biblioteca",
        public: false,
      },
    },
    provideRouter([
      {
        path: "",
        loadComponent: () =>
          import("../../../modules/servicios").then((m) => m.ServicesComponent),
      },
      { path: "**", redirectTo: "" },
    ]),
  ],
}).catch(console.error);
