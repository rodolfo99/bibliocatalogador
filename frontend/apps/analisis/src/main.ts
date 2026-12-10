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
        id: "analisis",
        title: "Análisis",
        role: "ANALYSIS",
        description: "Catalogación y autoridades",
        public: false,
      },
    },
    provideRouter([
      {
        path: "",
        loadComponent: () =>
          import("../../../modules/analisis").then((m) => m.AnalysisComponent),
      },
      { path: "**", redirectTo: "" },
    ]),
  ],
}).catch(console.error);
