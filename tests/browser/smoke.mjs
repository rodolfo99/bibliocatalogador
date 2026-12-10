import { chromium as playwright } from "playwright";
import path from "node:path";
import { fileURLToPath } from "node:url";
import fs from "node:fs";
const root = path.dirname(fileURLToPath(import.meta.url));
const output = path.join(root, "results", "capturas");
fs.mkdirSync(output, { recursive: true });
const browser = await playwright.launch({
  ...(process.env.CHROMIUM_PATH
    ? { executablePath: process.env.CHROMIUM_PATH }
    : {}),
  args: ["--no-sandbox", "--disable-dev-shm-usage", "--disable-gpu"],
  headless: true,
});
const ctx = await browser.newContext({
  viewport: { width: 1440, height: 1000 },
});
const page = await ctx.newPage();
const errors = [];
const checks = [];
page.on("pageerror", (e) => errors.push(e.message));
page.on("console", (msg) => {
  if (msg.type() === "error") errors.push(msg.text());
});
async function waitText(text) {
  await page
    .getByText(text, { exact: false })
    .first()
    .waitFor({ state: "visible", timeout: 12000 });
}
async function login(port) {
  await page.goto("http://127.0.0.1:" + port);
  await page
    .getByRole("heading", { name: "Iniciar sesión", exact: true })
    .waitFor();
  await page
    .getByLabel("Usuario", { exact: true })
    .fill(process.env.ADMIN_USER);
  await page
    .getByLabel("Contraseña", { exact: true })
    .fill(process.env.ADMIN_PASSWORD);
  await page
    .getByRole("button", { name: "Entrar al módulo →", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Salir", exact: true })
    .waitFor({ timeout: 15000 });
}
async function screenshot(name) {
  await page.evaluate(() => window.scrollTo(0, 0));
  await page.screenshot({ path: output + "/" + name + ".png", fullPage: true });
}
try {
  if (process.env.BF_SCREENSHOT_ONLY === "true") {
    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto("http://127.0.0.1:4204");
    await waitText("Explora el acervo");
    await screenshot("08-consultas-movil");
    if (
      await page.evaluate(
        () => document.documentElement.scrollWidth > window.innerWidth,
      )
    )
      throw Error("Desbordamiento horizontal móvil");
    console.log("Captura móvil actualizada");
    await browser.close();
    process.exit(0);
  }
  await page.goto("http://127.0.0.1:4204");
  await waitText("El jardín de los algoritmos");
  await screenshot("01-consultas");
  await page
    .getByRole("button", { name: "Búsqueda avanzada", exact: true })
    .click();
  await page.getByLabel("Autor", { exact: true }).fill("Ana Torres");
  await page
    .getByRole("button", { name: "Buscar en el catálogo", exact: true })
    .click();
  await waitText("1 obras encontradas");
  await page.getByRole("button", { name: "Ver ficha →", exact: true }).click();
  await waitText("BIB-0001");
  checks.push("OPAC: filtros y ficha con ejemplares");
  await login(4205);
  await waitText("OBRAS CATALOGADAS");
  await screenshot("02-administracion");
  await page
    .getByRole("button", { name: "Usuarios y permisos", exact: true })
    .click();
  await page
    .getByRole("button", { name: "+ Nuevo usuario", exact: true })
    .click();
  await page
    .getByLabel("Nombre de usuario", { exact: true })
    .fill("ui-" + Date.now());
  await page
    .getByLabel("Nombre para mostrar", { exact: true })
    .fill("Personal UI de prueba");
  await page
    .getByLabel("Contraseña inicial", { exact: true })
    .fill("Prueba-UI-password-123!");
  await page
    .getByRole("button", { name: "Guardar cuenta", exact: true })
    .click();
  await waitText("Cuenta guardada");
  checks.push("Administración: alta de personal desde Angular");
  await login(4201);
  await waitText("Catálogo de obras");
  await screenshot("03-analisis");
  await page.getByRole("button", { name: "+ Nueva obra", exact: true }).click();
  await page
    .locator('input[name="title"]')
    .fill("Ficha validada desde Angular");
  await page.locator('select[name="status"]').selectOption("PUBLISHED");
  await page.locator('input[name="classification"]').fill("004");
  await page.getByRole("button", { name: "Guardar obra", exact: true }).click();
  await waitText("Obra guardada");
  await page
    .getByRole("button", { name: "+ Nueva edición", exact: true })
    .click();
  await page.locator('input[name="publisher"]').fill("Editorial de pruebas");
  await page
    .getByRole("button", { name: "Guardar edición", exact: true })
    .click();
  await waitText("Edición guardada");
  await page
    .getByRole("button", { name: "Validar BIBFRAME", exact: true })
    .click();
  await waitText("cumple el perfil SHACL");
  checks.push("Análisis: nueva obra, edición y validación BIBFRAME");
  await login(4202);
  await waitText("Acervo de la biblioteca");
  await screenshot("04-inventario");
  await page
    .getByRole("button", { name: "Inventario físico", exact: true })
    .click();
  await page.locator('input[name="name"]').fill("Conteo desde Angular");
  await page
    .getByRole("button", { name: "Crear inventario", exact: true })
    .click();
  await waitText("Inventario abierto");
  await page.locator('input[name="scan"]').fill("BIB-0002");
  await page
    .getByRole("button", { name: "Registrar lectura", exact: true })
    .click();
  await waitText("Ejemplar registrado: BIB-0002");
  checks.push("Inventario: apertura y lectura de código");
  await login(4203);
  await page.locator("bf-lookup select").waitFor();
  const labels = await page.locator("bf-lookup option").allTextContents();
  const reader = labels.find((s) => s.includes("LECTOR-001"));
  if (!reader) throw Error("Falta lector demo");
  await page.locator("bf-lookup select").selectOption({ label: reader });
  await page.locator('input[name="barcode"]').fill("BIB-0001");
  await page
    .getByRole("button", { name: "Prestar ejemplar", exact: true })
    .click();
  await waitText("Préstamo registrado");
  await screenshot("05-prestamos");
  let row = page.locator("tbody tr").filter({ hasText: "BIB-0001" });
  await row.getByRole("button", { name: "Renovar", exact: true }).click();
  await waitText("Renovado hasta");
  page.once("dialog", (d) => d.accept());
  await row.getByRole("button", { name: "Devolver", exact: true }).click();
  await waitText("Devolución registrada");
  checks.push("Préstamos: préstamo, renovación y devolución");
  await login(4206);
  await waitText("Pedidos de material bibliográfico");
  await screenshot("06-adquisiciones");
  checks.push("Adquisiciones: lista real de pedidos");
  await login(4207);
  await waitText("Registrar atención");
  await page.locator('input[name="quantity"]').fill("3");
  await page
    .getByRole("button", { name: "Guardar servicio", exact: true })
    .click();
  await waitText("Servicio registrado");
  await screenshot("07-servicios");
  checks.push("Servicios: guardar y consultar resumen");

  // Herramientas ampliadas: altas reales a través de formularios Angular.
  const suffix = Date.now().toString();
  async function operation(id) {
    await page.getByLabel("Seleccionar proceso").selectOption(id);
    await page.locator("bf-operations h3").waitFor();
  }
  async function firstLibrary() {
    const sel = page
      .locator("bf-operations")
      .getByLabel("Biblioteca", { exact: true });
    await page.waitForFunction(
      () => document.querySelector("bf-operations select") !== null,
    );
    await sel.selectOption({ index: 1 });
  }
  await page.goto("http://127.0.0.1:4206");
  await page.getByRole("button", { name: "Salir", exact: true }).waitFor();
  await operation("funds");
  await page
    .locator("bf-operations")
    .getByLabel("Nombre", { exact: true })
    .fill("Fuente Angular " + suffix);
  await page
    .locator("bf-operations")
    .getByLabel("Monto asignado", { exact: true })
    .fill("5000");
  await page
    .locator("bf-operations")
    .getByLabel("Inicio", { exact: true })
    .fill("2026-01-01");
  await page
    .locator("bf-operations")
    .getByLabel("Fin", { exact: true })
    .fill("2027-12-31");
  await page
    .locator("bf-operations")
    .getByRole("button", { name: "Guardar registro", exact: true })
    .click();
  await waitText("Operación completada.");
  await waitText("Fuente Angular " + suffix);
  checks.push("Adquisiciones v2: fuente de financiamiento desde Angular");
  await page.goto("http://127.0.0.1:4203");
  await page.getByRole("button", { name: "Salir", exact: true }).waitFor();
  await operation("profiles");
  await page
    .locator("bf-operations")
    .getByLabel("Grupo de lectores", { exact: true })
    .fill("Grupo Angular " + suffix);
  await page
    .locator("bf-operations")
    .getByRole("button", { name: "Guardar registro", exact: true })
    .click();
  await waitText("Operación completada.");
  await waitText("Grupo Angular " + suffix);
  checks.push("Préstamos v2: grupo y política desde Angular");
  await page.goto("http://127.0.0.1:4201");
  await page.getByRole("button", { name: "Salir", exact: true }).waitFor();
  await operation("templates");
  await page
    .locator("bf-operations")
    .getByLabel("Nombre de plantilla", { exact: true })
    .fill("Plantilla Angular " + suffix);
  await page
    .locator("bf-operations")
    .getByRole("button", { name: "Guardar registro", exact: true })
    .click();
  await waitText("Operación completada.");
  await waitText("Plantilla Angular " + suffix);
  checks.push("Análisis v2: plantilla de captura desde Angular");
  await page.goto("http://127.0.0.1:4202");
  await page.getByRole("button", { name: "Salir", exact: true }).waitFor();
  await operation("filtered-stock");
  await firstLibrary();
  await page
    .locator("bf-operations")
    .getByLabel("Nombre del inventario", { exact: true })
    .fill("Inventario filtrado Angular " + suffix);
  await page
    .locator("bf-operations")
    .getByRole("button", { name: "Guardar registro", exact: true })
    .click();
  await waitText("Operación completada.");
  checks.push("Inventario v2: apertura con filtros desde Angular");
  await page.goto("http://127.0.0.1:4207");
  await page.getByRole("button", { name: "Salir", exact: true }).waitFor();
  await operation("resources");
  await firstLibrary();
  await page
    .locator("bf-operations")
    .getByLabel("Nombre del recurso", { exact: true })
    .fill("Sala Angular " + suffix);
  await page
    .locator("bf-operations")
    .getByRole("button", { name: "Guardar registro", exact: true })
    .click();
  await waitText("Operación completada.");
  checks.push("Servicios v2: recurso reservable desde Angular");
  await page.goto("http://127.0.0.1:4205");
  await page.getByRole("button", { name: "Salir", exact: true }).waitFor();
  await operation("reference");
  await page
    .locator("bf-operations")
    .getByLabel("Clave", { exact: true })
    .fill("ESC-" + suffix);
  await page
    .locator("bf-operations")
    .getByLabel("Nombre", { exact: true })
    .fill("Escuela Angular " + suffix);
  await page
    .locator("bf-operations")
    .getByRole("button", { name: "Guardar registro", exact: true })
    .click();
  await waitText("Operación completada.");
  checks.push("Administración v2: catálogo de escuelas desde Angular");
  await login(4208);
  await waitText("Conocimiento que se conserva");
  await page
    .getByRole("button", { name: "Colecciones y permisos", exact: true })
    .click();
  await page
    .getByLabel("Nombre de colección", { exact: true })
    .fill("Colección Angular " + suffix);
  await page
    .getByLabel("Descripción de colección", { exact: true })
    .fill("Colección de publicaciones verificadas");
  await page
    .getByRole("button", { name: "Crear colección", exact: true })
    .click();
  await waitText("Colección creada.");
  await page
    .getByRole("button", { name: "Depósitos digitales", exact: true })
    .click();
  await page
    .getByRole("button", { name: "+ Nuevo depósito", exact: true })
    .click();
  await page
    .getByLabel("Colección del depósito", { exact: true })
    .selectOption({ label: "Colección Angular " + suffix });
  await page
    .getByLabel("Título del depósito", { exact: true })
    .fill("Publicación Angular " + suffix);
  await page
    .getByLabel("Autor o creador", { exact: true })
    .fill("Autor de prueba");
  await page
    .getByLabel("Resumen o descripción", { exact: true })
    .fill(
      "Documento depositado, revisado y publicado mediante la interfaz Angular.",
    );
  await page
    .getByLabel("Licencia o declaración de derechos", { exact: true })
    .fill("CC BY 4.0");
  await page
    .getByLabel("Acceso al archivo", { exact: true })
    .selectOption("PUBLIC");
  await page
    .getByRole("button", { name: "Guardar depósito", exact: true })
    .click();
  await waitText("Depósito guardado.");
  await page
    .locator('input[name="file"]')
    .setInputFiles({
      name: "documento-angular.txt",
      mimeType: "text/plain",
      buffer: Buffer.from("Archivo verificado desde Angular\n"),
    });
  await page
    .getByRole("button", { name: "Cargar nueva versión", exact: true })
    .click();
  await waitText("Nueva versión guardada");
  await page
    .getByRole("button", { name: "Enviar a revisión", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Aprobar y publicar", exact: true })
    .waitFor();
  await page
    .getByRole("button", { name: "Aprobar y publicar", exact: true })
    .click();
  await page.getByText("Publicado", { exact: true }).first().waitFor();
  await screenshot("09-repositorio");
  checks.push(
    "Repositorio: colección, depósito, carga, revisión y publicación desde Angular",
  );
  await page.goto("http://127.0.0.1:4204");
  await page
    .getByLabel("Buscar en el repositorio", { exact: true })
    .fill("Publicación Angular " + suffix);
  await page
    .getByRole("button", { name: "Buscar publicaciones", exact: true })
    .click();
  await page
    .getByRole("heading", {
      name: "Publicación Angular " + suffix,
      exact: true,
    })
    .waitFor();
  const downloadEvent = page.waitForEvent("download");
  await page
    .getByRole("button", { name: "Descargar archivo", exact: true })
    .click();
  const downloaded = await downloadEvent;
  const downloadedPath = await downloaded.path();
  if (
    fs.readFileSync(downloadedPath, "utf8") !==
    "Archivo verificado desde Angular\n"
  )
    throw Error("Contenido de descarga distinto");
  checks.push("OPAC: descarga anónima de la versión publicada");
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("http://127.0.0.1:4204");
  await waitText("Explora el acervo");
  await screenshot("08-consultas-movil");
  const horizontal = await page.evaluate(
    () => document.documentElement.scrollWidth > window.innerWidth,
  );
  if (horizontal) throw Error("Desbordamiento horizontal móvil");
  checks.push("Vista móvil 390 px sin desbordamiento");
  if (errors.length) throw Error("Errores JS: " + errors.join("\n"));
  const result = { passed: checks.length, checks, consoleErrors: errors };
  fs.writeFileSync(
    path.join(root, "results", "result.json"),
    JSON.stringify(result, null, 2),
  );
  console.log(JSON.stringify(result, null, 2));
} catch (e) {
  fs.writeFileSync(
    path.join(root, "results", "failure.html"),
    await page.content(),
  );
  await page.screenshot({
    path: path.join(root, "results", "failure.png"),
    fullPage: true,
  });
  console.log(JSON.stringify({ errors, checks }));
  throw e;
} finally {
  await browser.close();
}
