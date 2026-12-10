#!/usr/bin/env python3
"""Verificación física offline de los objetos inmutables del repositorio.
Uso: python3 scripts/check-repository.py /ruta/repository metadata.csv
metadata.csv debe contener storage_key,sha256,byte_size exportados por un administrador.
"""
import csv,hashlib,pathlib,sys
root=pathlib.Path(sys.argv[1]).resolve();errors=[];checked=0
with open(sys.argv[2],newline='',encoding='utf-8-sig') as f:
 for r in csv.DictReader(f):
  p=(root/r['storage_key']).resolve()
  if p.parent!=root or not p.is_file():errors.append(r['storage_key']+': ausente');continue
  h=hashlib.file_digest(open(p,'rb'),'sha256').hexdigest()
  if h!=r['sha256'] or p.stat().st_size!=int(r['byte_size']):errors.append(p.name+': integridad incorrecta')
  checked+=1
print('Objetos comprobados:',checked)
print('\n'.join(errors) if errors else 'Integridad verificada.')
raise SystemExit(1 if errors else 0)
