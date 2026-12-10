#!/usr/bin/env python3
"""Pruebas de aceptación HTTP. Ejecutar únicamente sobre una base de pruebas.
No requiere dependencias Python externas. Crea registros con un prefijo único.
"""
import json, os, sys, urllib.request, urllib.error, uuid, datetime, concurrent.futures, time
BASE=os.environ.get('BF_URL','http://localhost:8080').rstrip('/')+'/api'
PASSWORD=os.environ['ADMIN_PASSWORD']; USER=os.environ.get('ADMIN_USER','admin')
SUFFIX=uuid.uuid4().hex[:8]; checks=[]; token=''

def request(method,path,body=None,expected=200,auth=None,raw=False):
    h={'Content-Type':'application/json'}
    if auth is None: auth=token
    if auth: h['Authorization']='Bearer '+auth
    req=urllib.request.Request(BASE+path,data=None if body is None else json.dumps(body).encode(),headers=h,method=method)
    try:
        with urllib.request.urlopen(req,timeout=30) as r: status=r.status;data=r.read()
    except urllib.error.HTTPError as e: status=e.code;data=e.read()
    assert status==expected, f'{method} {path}: esperado {expected}, recibido {status}: {data[:800].decode(errors="replace")}'
    return data.decode('utf-8-sig') if raw else (json.loads(data) if data else None)

def ok(name): checks.append(name);print('OK · '+name,flush=True)
def create_work(title,status='DRAFT'):
    return request('POST','/catalog/works',dict(title=title,subtitle='',language='spa',summary='Catálogo de prueba sobre bibliotecas y algoritmos',classification='020',classificationScheme='DDC',status=status,version=0,contributions=[{'authorityId':author['id'],'role':'aut'}],subjects=[topic['id']]))
def reader(card,active=True):
    return request('POST','/circulation/patrons',{'cardNumber':card,'fullName':'Lector '+card,'email':'','active':active,'expiresOn':str(datetime.date.today()+datetime.timedelta(days=365)),'version':0})

request('GET','/admin/dashboard',expected=401,auth='');ok('Administración exige autenticación')
login=request('POST','/auth/login',{'username':USER,'password':PASSWORD},auth='');token=login['token']
request('GET','/auth/me');ok('Inicio de sesión y perfil de permisos')
roles=request('POST','/admin/users',{'username':'staff-'+SUFFIX,'displayName':'Análisis QA','password':'Test-only-password-123!','active':True,'roles':['ANALYSIS']})
staff_login=request('POST','/auth/login',{'username':'staff-'+SUFFIX,'password':'Test-only-password-123!'},auth='')
request('GET','/admin/users',expected=403,auth=staff_login['token']);request('GET','/circulation/patrons',expected=403,auth=staff_login['token']);ok('Permisos aplicados por el servidor, sin acceso cruzado')
request('PUT','/admin/users/'+roles['id'],{'username':'staff-'+SUFFIX,'displayName':'Análisis QA','password':'','active':False,'roles':['ANALYSIS']})
request('GET','/auth/me',expected=401,auth=staff_login['token']);ok('Desactivar usuario revoca sesiones')
author=request('POST','/catalog/authorities',{'label':'Autor QA '+SUFFIX,'kind':'PERSON','externalUri':'','version':0})
topic=request('POST','/catalog/authorities',{'label':'Bibliotecas QA '+SUFFIX,'kind':'TOPIC','externalUri':'','version':0})
work=create_work('Catálogo de prueba '+SUFFIX)
request('GET','/public/catalog/'+work['id'],expected=404,auth='');ok('Los borradores no se exponen en el OPAC')
body={**work,'contributions':[{'authorityId':author['id'],'role':'aut'}],'subjects':[topic['id']],'status':'PUBLISHED'}
work=request('PUT','/catalog/works/'+work['id'],body)
request('PUT','/catalog/works/'+work['id'],body,expected=409);ok('Control de versión impide sobrescrituras de catalogación')
instance=request('POST','/catalog/instances',{'workId':work['id'],'title':work['title'],'isbn':'QA-'+SUFFIX,'publisher':'Editorial QA','publicationPlace':'Colima','publicationYear':2026,'edition':'1','extent':'100 páginas','carrier':'volume','version':0})
library=request('GET','/reference/libraries')[0]
barcode='QA-'+SUFFIX
copy=request('POST','/inventory/items',{'instanceId':instance['id'],'libraryId':library['id'],'barcode':barcode,'shelfmark':'020 QA'})
request('POST','/inventory/items',{'instanceId':instance['id'],'libraryId':library['id'],'barcode':barcode,'shelfmark':''},expected=409);ok('Código de barras único')
result=request('GET','/public/catalog?q='+SUFFIX+'&author=QA&isbn=QA-'+SUFFIX+'&subject=QA&available=true',auth='')
assert result['total']==1,result
record=request('GET','/public/catalog/'+work['id'],auth='');assert record['instances'][0]['items'][0]['barcode']==barcode;ok('Consulta combinada y disponibilidad pública')
validation=request('GET','/catalog/works/'+work['id']+'/validate');assert validation['conforms'],validation
for fmt in ['turtle','rdfxml','jsonld']:
    text=request('GET','/catalog/works/'+work['id']+'/rdf?format='+fmt,raw=True);assert 'bibframe' in text
ok('RDF Turtle, RDF/XML y JSON-LD; validación SHACL')
request('POST','/admin/rdf/rebuild',{})
query='PREFIX bf: <http://id.loc.gov/ontologies/bibframe/> SELECT ?obra WHERE { ?obra bf:title/bf:mainTitle '+json.dumps(work['title'])+' . } LIMIT 20'
for attempt in range(6):
    graph=request('POST','/rdf/select',{'query':query})
    if graph['results']['bindings']: break
    time.sleep(1)
assert graph['results']['bindings'],graph
ok('Reconstrucción del grafo y SELECT SPARQL con resultados reales')
request('POST','/rdf/select',{'query':'SELECT * WHERE { SERVICE <http://example.org/sparql> {?s ?p ?o} }'},expected=400)
request('POST','/rdf/select',{'query':'SELECT * WHERE { FILTER EXISTS { SERVICE <http://example.org/sparql> {?s ?p ?o} } }'},expected=400)
request('POST','/rdf/select',{'query':'SELECT * FROM <http://example.org/x> WHERE {?s ?p ?o}'},expected=400)
request('POST','/rdf/select',{'query':'DELETE WHERE {?s ?p ?o}'},expected=400);ok('SPARQL bloquea escritura, federación y carga remota')
reader1=reader('QA-A-'+SUFFIX);reader2=reader('QA-B-'+SUFFIX);blocked=reader('QA-C-'+SUFFIX,False)
request('POST','/circulation/loans',{'patronId':blocked['id'],'barcode':barcode},expected=409);ok('Lector bloqueado no puede obtener préstamos')
loan=request('POST','/circulation/loans',{'patronId':reader1['id'],'barcode':barcode})
request('POST','/circulation/loans',{'patronId':reader2['id'],'barcode':barcode},expected=409)
request('PUT','/inventory/items/'+copy['id'],{'status':'WITHDRAWN','libraryId':library['id'],'shelfmark':'','version':1},expected=409);ok('Exclusividad del préstamo y protección de ejemplares prestados')
request('POST','/circulation/loans/'+loan['id']+'/renew',{})
request('POST','/circulation/loans/'+loan['id']+'/renew',{})
request('POST','/circulation/loans/'+loan['id']+'/renew',{},expected=409);ok('Límite de renovaciones')
reserve=request('POST','/circulation/reservations',{'patronId':reader2['id'],'workId':work['id']})
request('POST','/circulation/loans/'+loan['id']+'/return',{})
request('POST','/circulation/loans/'+loan['id']+'/return',{},expected=409)
request('POST','/circulation/loans',{'patronId':reader1['id'],'barcode':barcode},expected=409)
loan2=request('POST','/circulation/loans',{'patronId':reader2['id'],'barcode':barcode})
request('POST','/circulation/reservations/'+reserve['id']+'/cancel',{},expected=409);ok('Prioridad y cumplimiento de reservas; devolución única')
stock=request('POST','/inventory/stocktakes',{'libraryId':library['id'],'name':'QA '+SUFFIX})
assert stock['summary']['justifiedLoan']>=1
s=request('POST','/inventory/stocktakes/'+stock['id']+'/scan',{'barcode':barcode});s2=request('POST','/inventory/stocktakes/'+stock['id']+'/scan',{'barcode':barcode});assert s['summary']['seen']==s2['summary']['seen']
request('POST','/inventory/stocktakes/'+stock['id']+'/scan',{'barcode':'MISSING-'+SUFFIX},expected=409)
request('POST','/inventory/stocktakes/'+stock['id']+'/close',{})
request('POST','/inventory/stocktakes/'+stock['id']+'/scan',{'barcode':barcode},expected=409);ok('Inventario: fotografía inicial, repetición, códigos ajenos y cierre')
order=request('POST','/acquisitions/orders',{'supplier':'Proveedor QA','reference':'QA-'+SUFFIX,'libraryId':library['id'],'instanceId':instance['id'],'quantity':3,'unitPrice':20,'currency':'MXN'})
request('POST','/acquisitions/orders/'+order['id']+'/receive',{'barcodes':['NEW-'+SUFFIX,barcode],'shelfmark':'QA'},expected=409)
assert request('GET','/inventory/items?q=NEW-'+SUFFIX)['total']==0;ok('Recepción atómica: un duplicado revierte todos los ejemplares del lote')
r=request('POST','/acquisitions/orders/'+order['id']+'/receive',{'barcodes':['NEW1-'+SUFFIX,'NEW2-'+SUFFIX],'shelfmark':'QA'});assert r['status']=='PARTIAL'
r=request('POST','/acquisitions/orders/'+order['id']+'/receive',{'barcodes':['NEW3-'+SUFFIX],'shelfmark':'QA'});assert r['status']=='RECEIVED'
request('POST','/acquisitions/orders/'+order['id']+'/receive',{'barcodes':['NEW4-'+SUFFIX],'shelfmark':'QA'},expected=409);ok('Recepciones parciales y cierre del pedido')
request('POST','/services/entries',{'libraryId':library['id'],'kind':'REFERENCE','quantity':2,'serviceOn':str(datetime.date.today()),'notes':'QA '+SUFFIX})
assert len(request('GET','/services/summary?from='+str(datetime.date.today())+'&to='+str(datetime.date.today())))>0;ok('Registro y resumen de servicios')
for name in ['catalog','items','loans','services','acquisitions']:
    assert len(request('GET','/admin/reports/'+name,raw=True))>0
ok('Reportes CSV de los cinco conjuntos de datos')
# Carrera simultánea de dos lectores sobre un ejemplar libre.
request('POST','/circulation/loans/'+loan2['id']+'/return',{})
def compete(p):
    try:return request('POST','/circulation/loans',{'patronId':p,'barcode':barcode})
    except AssertionError as e:
        assert 'recibido 409' in str(e),str(e);return None
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool: race=list(pool.map(compete,[reader1['id'],reader2['id']]))
assert sum(r is not None for r in race)==1
ok('Dos solicitudes simultáneas: sólo un préstamo aceptado')
request('GET','/admin/dashboard');assert request('GET','/admin/audit')['total']>0;ok('Indicadores y bitácora disponibles')
request('POST','/auth/logout',{});request('GET','/auth/me',expected=401);ok('Cerrar sesión invalida el token')
print(json.dumps({'passed':len(checks),'checks':checks,'prefix':SUFFIX},ensure_ascii=False,indent=2))
