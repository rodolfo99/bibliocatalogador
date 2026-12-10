import {spawnSync} from 'node:child_process';
for (const app of ["analisis", "inventario", "prestamos", "consultas", "administracion", "adquisiciones", "servicios", "repositorio", "opac"]) {
 const r=spawnSync(process.execPath,['node_modules/@angular/cli/bin/ng.js','build',app],{stdio:'inherit'});
 if(r.status!==0) process.exit(r.status??1);
}
