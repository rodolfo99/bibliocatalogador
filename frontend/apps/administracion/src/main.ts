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
        id: "administracion",
        title: "Administración",
        role: "ADMIN",
        description: "Usuarios, políticas y estado del servidor",
        public: false,
      },
    },
    provideRouter([
      {
        path: "",
        loadComponent: () =>
          import("../../../modules/administracion").then(
            (m) => m.AdminComponent,
          ),
      },
      { path: "**", redirectTo: "" },
    ]),
  ],
}).catch(console.error);
