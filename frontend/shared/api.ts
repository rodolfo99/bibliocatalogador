import { Injectable, InjectionToken, inject, signal } from "@angular/core";
import { HttpClient, HttpInterceptorFn } from "@angular/common/http";
import { firstValueFrom, catchError, throwError } from "rxjs";
export interface ModuleInfo {
  id: string;
  title: string;
  role: string;
  description: string;
  public: boolean;
}
export const MODULE = new InjectionToken<ModuleInfo>("BiblioFrameModule");
export interface User {
  id: string;
  username: string;
  displayName: string;
  roles: string[];
}
export interface Page<T = any> {
  items: T[];
  total: number;
  page: number;
  size: number;
}
@Injectable({ providedIn: "root" })
export class Session {
  user = signal<User | null>(null);
  token = signal(sessionStorage.getItem("bf-token") || "");
  save(token: string, user: User) {
    sessionStorage.setItem("bf-token", token);
    this.token.set(token);
    this.user.set(user);
  }
  clear() {
    sessionStorage.removeItem("bf-token");
    this.token.set("");
    this.user.set(null);
  }
  allowed(role: string) {
    return (
      this.user()?.roles.some(
        (x) =>
          x === "ADMIN" ||
          x === role ||
          (role === "REPOSITORY" && x === "REPOSITORY_REVIEW"),
      ) || false
    );
  }
}
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const session = inject(Session);
  if (session.token() && req.url.startsWith("/api/"))
    req = req.clone({
      setHeaders: { Authorization: "Bearer " + session.token() },
    });
  return next(req).pipe(
    catchError((e) => {
      if (e.status === 401 && !req.url.endsWith("/login")) session.clear();
      return throwError(() => e);
    }),
  );
};
@Injectable({ providedIn: "root" })
export class Api {
  private http = inject(HttpClient);
  get<T = any>(
    path: string,
    params: Record<string, string | number | boolean> = {},
  ): Promise<T> {
    return firstValueFrom(this.http.get<T>("/api" + path, { params }));
  }
  post<T = any>(path: string, body: unknown = {}): Promise<T> {
    return firstValueFrom(this.http.post<T>("/api" + path, body));
  }
  put<T = any>(path: string, body: unknown): Promise<T> {
    return firstValueFrom(this.http.put<T>("/api" + path, body));
  }
  delete<T = any>(path: string): Promise<T> {
    return firstValueFrom(this.http.delete<T>("/api" + path));
  }
  text(path: string): Promise<string> {
    return firstValueFrom(
      this.http.get("/api" + path, { responseType: "text" }),
    );
  }
  async download(path: string, filename: string) {
    const blob = await firstValueFrom(
      this.http.get("/api" + path, { responseType: "blob" }),
    );
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = filename;
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
}
export abstract class Panel {
  api = inject(Api);
  error = "";
  message = "";
  busy = false;
  async run(fn: () => Promise<void>) {
    if (this.busy) return;
    this.busy = true;
    this.error = "";
    this.message = "";
    try {
      await fn();
    } catch (e: any) {
      this.error =
        e.error?.detail ||
        e.error?.message ||
        (e.status === 0
          ? "No se pudo conectar con el servidor."
          : e.status === 403
            ? "No tiene permiso para esta operación."
            : "No se pudo completar la operación.");
    } finally {
      this.busy = false;
    }
  }
}
export const emptyPage = (): Page => ({
  items: [],
  total: 0,
  page: 0,
  size: 20,
});
export const today = () => new Date().toISOString().slice(0, 10);
