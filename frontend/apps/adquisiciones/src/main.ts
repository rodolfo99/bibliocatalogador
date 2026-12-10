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
        id: "adquisiciones",
        title: "Adquisiciones",
        role: "ACQUISITIONS",
        description: "Pedidos y recepción de materiales",
        public: false,
      },
    },
    provideRouter([
      {
        path: "",
        loadComponent: () =>
          import("../../../modules/adquisiciones").then(
            (m) => m.AcquisitionsComponent,
          ),
      },
      { path: "**", redirectTo: "" },
    ]),
  ],
}).catch(console.error);
