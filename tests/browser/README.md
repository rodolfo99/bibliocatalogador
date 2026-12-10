# Pruebas Angular v2

Requieren los ocho clientes disponibles en 127.0.0.1:4201–4208 y una instalación de prueba nueva con DEMO_DATA=true. Crean cuentas, catálogo y publicaciones de prueba; no ejecutar sobre datos de producción.

```bash
cd tests/browser
npm install
npx playwright install chromium
export ADMIN_USER=admin
read -rs -p 'Contraseña de prueba: ' ADMIN_PASSWORD
export ADMIN_PASSWORD
npm test
```

Si instala dependencias del navegador en Linux, use la documentación de Playwright para su distribución. Puede indicar un Chromium existente con CHROMIUM_PATH. Los resultados y capturas se guardan en results/. Las 16 comprobaciones cubren la operación original, las nuevas altas por módulo, el repositorio completo y una descarga anónima. Se verifican errores JavaScript y desbordamiento móvil.
