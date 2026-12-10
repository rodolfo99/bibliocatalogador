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
        id: "repositorio",
        title: "Repositorio",
        role: "REPOSITORY",
        description: "Colecciones digitales, depósitos y preservación",
        public: false,
      },
    },
    provideRouter([
      {
        path: "",
        loadComponent: () =>
          import("../../../modules/repositorio").then(
            (m) => m.RepositoryComponent,
          ),
      },
      { path: "**", redirectTo: "" },
    ]),
  ],
}).catch(console.error);
