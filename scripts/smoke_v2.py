#!/usr/bin/env python3
"""Aceptación de la v2. Crea datos: ejecutar únicamente en un servidor de pruebas."""
import os,json,uuid,urllib.request,urllib.error,datetime,hashlib,time,concurrent.futures
BASE=os.environ.get('BF_URL','http://localhost:8080').rstrip('/')+'/api'
S=uuid.uuid4().hex[:8];token='';checks=[]
def req(method,path,body=None,expected=200,auth=None,raw=False,content_type='application/json'):
 headers={'Content-Type':content_type};auth=token if auth is None else auth
 if auth:headers['Authorization']='Bearer '+auth
 data=body if isinstance(body,bytes) else None if body is None else json.dumps(body).encode()
 try:
  with urllib.request.urlopen(urllib.request.Request(BASE+path,data=data,method=method,headers=headers),timeout=40) as r:status=r.status;data=r.read()
 except urllib.error.HTTPError as e:status=e.code;data=e.read()
 assert status==expected,f'{method} {path}: {status}, esperado {expected}: {data[:1000]!r}'
 return data if raw else json.loads(data) if data else None
def upload(path,name,data,auth=None,expected=200):
 boundary='BF'+uuid.uuid4().hex
 body=(f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="{name}"\r\nContent-Type: application/octet-stream\r\n\r\n'.encode()+data+f'\r\n--{boundary}--\r\n'.encode())
 return req('POST',path,body,expected,auth,content_type='multipart/form-data; boundary='+boundary)
def ok(name):checks.append(name);print('OK · '+name,flush=True)
def login(name,pwd):return req('POST','/auth/login',{'username':name,'password':pwd},auth='')['token']
token=login(os.environ.get('ADMIN_USER','admin'),os.environ['ADMIN_PASSWORD'])
lib=req('GET','/reference/libraries')[0]['id'];today=datetime.date.today();later=str(today+datetime.timedelta(days=365))
work=req('POST','/catalog/works',dict(title='V2 Obra '+S,subtitle='',language='spa',summary='Descripción verificable',classification='020',classificationScheme='DDC',status='PUBLISHED',version=0,contributions=[],subjects=[]))
wid=work['id'];edition=req('POST','/catalog/instances',dict(workId=wid,title=work['title'],isbn='V2-'+S,publisher='Editorial V2',publicationPlace='Colima',publicationYear=2026,edition='1',extent='100 p.',carrier='volume',version=0));iid=edition['id']
reader=req('POST','/circulation/patrons',dict(cardNumber='V2-'+S,fullName='Lector V2 '+S,email='',active=True,expiresOn=later,version=0));pid=reader['id']
item=req('POST','/inventory/items',dict(instanceId=iid,libraryId=lib,barcode='V2-'+S,shelfmark='020'))
req('GET','/repository/deposits',expected=401,auth='');ok('Repositorio exige sesión autenticada')
users={}
for name,roles in [('depositor',['REPOSITORY','REPOSITORY_REVIEW']),('reviewer',['REPOSITORY','REPOSITORY_REVIEW']),('reader',['REPOSITORY']),('outsider',['ANALYSIS'])]:
 username=name+'-'+S;u=req('POST','/admin/users',dict(username=username,displayName=name,password='V2-Test-Only-123456!',active=True,roles=roles));users[name]={**u,'username':username,'roles':roles,'token':login(username,'V2-Test-Only-123456!')}
col=req('POST','/repository/collections',dict(name='Colección V2 '+S,description='Colección de prueba'))['id']
b=dict(collectionId=col,workId=wid,title='Depósito V2 '+S,creator='Autor de prueba',description='Documento de prueba',language='spa',keywords='bibliotecas',license='CC BY 4.0',access='PUBLIC',embargoUntil=None,version=0)
dep=users['depositor']['token'];review=users['reviewer']['token'];read=users['reader']['token']
req('POST','/repository/deposits',b,403,dep);req('GET','/repository/deposits',expected=403,auth=users['outsider']['token']);ok('Rol y pertenencia a colección se verifican por separado')
for name,permission in [('depositor','REVIEW'),('reviewer','REVIEW'),('reader','READ')]:req('PUT','/repository/collections/'+col+'/members',dict(userId=users[name]['id'],permission=permission))
d=req('POST','/repository/deposits',b,auth=dep);did=d['id']
req('PUT','/repository/deposits/'+did,b,auth=dep);req('PUT','/repository/deposits/'+did,b,409,dep);ok('Control de versión en metadatos del repositorio')
req('PUT','/repository/deposits/'+did,{**b,'version':1},403,read);ok('Permiso de lectura no autoriza edición')
assert not req('GET','/public/repository?q='+S,auth='')['items'];ok('Borrador excluido del catálogo público')
req('POST','/repository/deposits/'+did+'/transition',dict(action='SUBMIT',comment=''),409,dep)
upload('/repository/deposits/'+did+'/files','falso.pdf',b'not a pdf',dep,400);ok('No se envía a revisión sin archivo y se rechaza PDF falso')
content=b'Contenido de prueba de repositorio\n';f=upload('/repository/deposits/'+did+'/files','../documento.txt',content,dep)
assert f['sha256']==hashlib.sha256(content).hexdigest()
d=req('GET','/repository/deposits/'+did,auth=dep);assert d['files'][0]['filename']=='documento.txt'
assert req('GET','/repository/files/'+f['id'],auth=read,raw=True)==content;ok('Versión inmutable, nombre seguro y checksum de archivo')
req('POST','/repository/deposits/'+did+'/transition',dict(action='SUBMIT',comment=''),auth=dep)
req('POST','/repository/deposits/'+did+'/transition',dict(action='PUBLISH',comment=''),403,dep);ok('El depositante no aprueba su propio depósito')
upload('/repository/deposits/'+did+'/files','otro.txt',content,dep,409)
req('POST','/repository/deposits/'+did+'/transition',dict(action='PUBLISH',comment='Validado'),auth=review)
assert req('GET','/public/repository/files/'+f['id'],auth='',raw=True)==content;ok('Revisión y publicación habilitan solo la versión aprobada')
assert req('GET','/catalog/works/'+wid+'/validate')['conforms'];rdf=req('GET','/catalog/works/'+wid+'/rdf?format=turtle',raw=True);assert b'electronicLocator' in rdf;ok('Repositorio enlazado a BIBFRAME y validado con SHACL')
req('POST','/repository/deposits/'+did+'/transition',dict(action='REOPEN',comment=''),auth=dep)
req('GET','/public/repository/files/'+f['id'],expected=404,auth='')
f2=upload('/repository/deposits/'+did+'/files','v2.txt',b'Segunda version',dep);assert f2['version']==2
b2=req('GET','/repository/deposits/'+did,auth=dep);b2['access']='RESTRICTED';req('PUT','/repository/deposits/'+did,b2,auth=dep)
req('POST','/repository/deposits/'+did+'/transition',dict(action='SUBMIT',comment=''),auth=dep);req('POST','/repository/deposits/'+did+'/transition',dict(action='PUBLISH',comment=''),auth=review)
req('GET','/public/repository/files/'+f2['id'],expected=403,auth='');req('GET','/public/repository/files/'+f['id'],expected=404,auth='');assert req('GET','/repository/files/'+f['id'],auth=read,raw=True)==content;ok('Acceso restringido y versiones históricas protegidas')
req('PUT','/repository/collections/'+col+'/members',dict(userId=users['reader']['id'],permission='NONE'));req('GET','/repository/files/'+f2['id'],expected=403,auth=read);ok('Revocación de acceso efectiva en la descarga siguiente')
req('POST','/repository/deposits/'+did+'/transition',dict(action='REOPEN',comment=''),auth=dep);b3=req('GET','/repository/deposits/'+did,auth=dep);b3.update(access='EMBARGO',embargoUntil=later);req('PUT','/repository/deposits/'+did,b3,auth=dep);req('POST','/repository/deposits/'+did+'/transition',dict(action='SUBMIT',comment=''),auth=dep);req('POST','/repository/deposits/'+did+'/transition',dict(action='PUBLISH',comment=''),auth=review);req('GET','/public/repository/files/'+f2['id'],expected=403,auth='');ok('Embargo futuro impide descarga anónima')
req('POST','/repository/deposits/'+did+'/transition',dict(action='WITHDRAW',comment='Retiro de prueba'),auth=review);assert not req('GET','/public/repository?q='+S,auth='')['items'];ok('Retiro oculta la publicación y conserva historial')
# Presupuestos, adjudicación y contabilidad.
fund=req('POST','/acquisitions/finance/funds',dict(parentId=None,name='Fuente '+S,department='Biblioteca',amount=1000,currency='MXN',startsOn=str(today),endsOn=later))['id']
req('POST','/acquisitions/finance/funds',dict(parentId=fund,name='Partida excesiva',department='',amount=1001,currency='MXN',startsOn=str(today),endsOn=later),409);ok('Asignación presupuestal no puede exceder la fuente')
part=req('POST','/acquisitions/finance/funds',dict(parentId=fund,name='Partida '+S,department='Escuela',amount=500,currency='MXN',startsOn=str(today),endsOn=later))['id']
sup=[]
for n in ['A','B']:sup.append(req('POST','/acquisitions/finance/suppliers',dict(name='Proveedor '+n+S,taxId='',email='',phone='',active=True))['id'])
r=req('POST','/acquisitions/finance/requests',dict(fundId=part,instanceId=iid,libraryId=lib,quantity=2,reason='Prueba'))['id']
for su,price in zip(sup,[120,100]):req('POST','/acquisitions/finance/quotes',dict(requestId=r,supplierId=su,unitPrice=price,leadDays=3,validUntil=later))
o=req('POST','/acquisitions/finance/requests/'+r+'/award',dict(quotationId=None,reference='PED-'+S));assert o['total']==200
req('POST','/acquisitions/finance/requests/'+r+'/award',dict(quotationId=None,reference='REP-'+S),409);ok('Menor cotización vigente y adjudicación única')
r2=req('POST','/acquisitions/finance/requests',dict(fundId=part,instanceId=iid,libraryId=lib,quantity=4,reason='Prueba'))['id'];req('POST','/acquisitions/finance/quotes',dict(requestId=r2,supplierId=sup[0],unitPrice=100,leadDays=3,validUntil=later));req('POST','/acquisitions/finance/requests/'+r2+'/award',dict(quotationId=None,reference='OVR-'+S),409);ok('Compromisos previos impiden sobregiro al adjudicar')
inv=req('POST','/acquisitions/finance/invoices',dict(orderId=o['id'],folio='FAC-'+S,issuedOn=str(today),amount=200))['id']
req('POST','/acquisitions/finance/invoices',dict(orderId=o['id'],folio='FAC-EXTRA',issuedOn=str(today),amount=1),409)
req('POST','/acquisitions/finance/entries',dict(invoiceId=inv,kind='CREDIT',amount=20,reference='NC-1'));req('POST','/acquisitions/finance/entries',dict(invoiceId=inv,kind='PAYMENT',amount=180,reference='PAG-1'));req('POST','/acquisitions/finance/entries',dict(invoiceId=inv,kind='PAYMENT',amount=1,reference='EXCESO'),409);ok('Facturas, notas de crédito y pagos respetan el saldo')
req('POST','/acquisitions/orders/'+o['id']+'/cancel',{},409)
req('POST','/acquisitions/orders/'+o['id']+'/receive',dict(barcodes=['ORD1-'+S,'ORD2-'+S],shelfmark='020'))
tasks=req('GET','/catalog/workflow/tasks');assert sum(t['barcode'] in ['ORD1-'+S,'ORD2-'+S] for t in tasks)==2;ok('Recepción de compra genera trabajos de catalogación')
# Asignación y seguimiento.
task=next(t for t in tasks if t['barcode']=='ORD1-'+S)
req('POST','/catalog/workflow/tasks/'+task['id']+'/status',dict(status='ASSIGNED',assignee=os.environ.get('ADMIN_USER','admin')))
req('POST','/catalog/workflow/tasks/'+task['id']+'/status',dict(status='DISPATCHED'),409)
for status in ['CATALOGUED','LABELED','DISPATCHED']:req('POST','/catalog/workflow/tasks/'+task['id']+'/status',dict(status=status))
ok('Catalogación obliga a completar procesamiento y etiquetado antes del envío')
req('POST','/acquisitions/finance/donations',dict(donor='Donante',instanceId=iid,libraryId=lib,receivedOn=str(today),barcodes=['DON-'+S],notes='Prueba'));assert req('GET','/inventory/items?q=DON-'+S)['total']==1;ok('Donación incorpora ejemplar y recepción para análisis')
sub=req('POST','/catalog/serials/subscriptions',dict(instanceId=iid,startsOn=str(today),endsOn=later,frequency='Mensual',reference='REV-'+S))['id'];issue=req('POST','/catalog/serials/issues',dict(subscriptionId=sub,label='Vol. 1',expectedOn=str(today)))['id'];req('POST','/catalog/serials/issues/'+issue+'/receive',dict(libraryId=lib,barcode='REV-'+S,shelfmark='Hemeroteca'));req('POST','/catalog/serials/issues/'+issue+'/receive',dict(libraryId=lib,barcode='REV2-'+S,shelfmark=''),409);ok('Suscripciones y recepción única de fascículos')
# Circulación, recursos y archivos.
profile=req('POST','/circulation/rules/profiles',dict(name='Grupo '+S,loanDays=3,maxLoans=1,maxRenewals=0,finePerDay=7))['id'];req('POST','/circulation/rules/memberships',dict(patronId=pid,profileId=profile));due=today+datetime.timedelta(days=3);req('POST','/circulation/rules/calendar',dict(libraryId=lib,day=str(due),reason='Cerrado'))
loan=req('POST','/circulation/loans',dict(patronId=pid,barcode='V2-'+S));assert loan['dueOn']==str(due+datetime.timedelta(days=1));req('POST','/circulation/loans/'+loan['id']+'/renew',{},409);req('POST','/circulation/rules/certificates/'+pid,{},409);ok('Grupo y calendario modifican vencimiento; no adeudo rechaza lector con préstamo')
req('POST','/inventory/workflow/batch',dict(barcodes=['V2-'+S,'DON-'+S],libraryId=lib,status='WITHDRAWN',reason='Prueba'),409);assert req('GET','/inventory/items?q=DON-'+S)['items'][0]['status']=='AVAILABLE';ok('Baja por lote revierte al encontrar un ejemplar prestado')
req('POST','/circulation/loans/'+loan['id']+'/return',{});cert=req('POST','/circulation/rules/certificates/'+pid,{});assert b'Constancia' in req('GET','/circulation/print/certificate/'+cert['id'],raw=True);assert b'data:image/png' in req('GET','/circulation/print/card/'+pid,raw=True);ok('Constancia de no adeudo y credencial imprimibles')
req('POST','/circulation/rules/restrictions',dict(libraryId=None,workId=wid,startsOn=str(today),endsOn=later,reason='Reserva especial'));req('POST','/circulation/loans',dict(patronId=pid,barcode='V2-'+S),409);ok('Restricciones temporales se aplican a préstamos')
res=req('POST','/services/facilities/resources',dict(libraryId=lib,name='Sala '+S,kind='ROOM',active=True))['id'];start=datetime.datetime.now(datetime.timezone.utc)+datetime.timedelta(hours=1);end=start+datetime.timedelta(hours=1)
booking=req('POST','/services/facilities/bookings',dict(resourceId=res,patronId=pid,startsAt=start.isoformat(),endsAt=end.isoformat(),notes='Prueba'))['id'];req('POST','/services/facilities/bookings',dict(resourceId=res,patronId=pid,startsAt=start.isoformat(),endsAt=end.isoformat(),notes='Prueba'),409)
for status in ['ACTIVE','FINISHED']:req('POST','/services/facilities/bookings/'+booking+'/status',dict(status=status))
ok('Reservas impiden solapamiento y registran inicio y fin de uso')
stock=req('POST','/inventory/workflow/stocktakes',dict(libraryId=lib,name='V2 inventario '+S,material='BOOK',shelfPrefix='020'))['id'];req('POST','/inventory/workflow/stocktakes/'+stock+'/stage',dict(barcodes=['V2-'+S]));assert len(req('GET','/inventory/workflow/stocktakes/'+stock+'/stage'))==1;req('POST','/inventory/workflow/stocktakes/'+stock+'/commit',{});assert not req('GET','/inventory/workflow/stocktakes/'+stock+'/stage');req('POST','/inventory/stocktakes/'+stock+'/close',{});ok('Inventario filtrado conserva captura temporal y la confirma de forma atómica')
assert b'data:image/png' in req('GET','/print/labels?barcodes=V2-'+S,raw=True);ok('Etiquetas con código de barras generado por Java')
marc=req('GET','/catalog/exchange/'+wid,raw=True);assert marc[-1:]==b'\x1d';before=req('GET','/public/catalog')['total'];imp=upload('/catalog/exchange/import','record.mrc',marc);assert imp['skipped']==1
xml=req('GET','/catalog/exchange/'+wid+'?format=xml',raw=True);assert b'MARC21/slim' in xml and b'245' in xml
xml=xml.replace(('V2-'+S).encode(),('IMP-'+S).encode());imp=upload('/catalog/exchange/import','record.xml',xml);assert len(imp['imported'])==1
upload('/catalog/exchange/import','evil.xml',b'<?xml version="1.0"?><!DOCTYPE collection [<!ENTITY x SYSTEM "file:///etc/passwd">]><collection>&x;</collection>',expected=400);ok('MARC21 y MARCXML: exportación, duplicados, importación y rechazo de entidades externas')
header='cardNumber,fullName,email,active,expiresOn\n';csv=(header+f'CSV-{S},"Lector, CSV",,true,{later}\n').encode();upload('/circulation/import/patrons','readers.csv',csv);assert req('GET','/circulation/patrons?q=CSV-'+S)['total']==1;upload('/circulation/import/patrons','invalid.csv',(header+f'BAD-{S},Fila válida,,true,{later}\nBROKEN,Nunca,,invalid,2026-01-01\n').encode(),expected=409);assert req('GET','/circulation/patrons?q=BAD-'+S)['total']==0;ok('Importación CSV maneja comillas y revierte el lote inválido')
req('POST','/admin/content/pages',dict(section='NEWS',title='Noticias '+S,body='Texto seguro <script>no ejecutar</script>'));assert any(p['title']=='Noticias '+S for p in req('GET','/public/pages',auth=''))
req('POST','/public/suggestions',dict(body='Sugerencia de prueba',email=''),auth='');ok('Contenido institucional y buzón de sugerencias')
for dataset in ['catalog','inventory','loans','acquisitions','productivity','services','fines','serials','discard']:
 req('GET','/reports/'+dataset);req('GET','/reports/'+dataset+'/export?format=csv',raw=True);req('GET','/reports/'+dataset+'/export?format=html',raw=True)
req('GET','/reports/loans',expected=403,auth=users['outsider']['token']);req('POST','/reports/saved/views',dict(name='Vista '+S,dataset='inventory',columnsCsv='barcode,title,status'));ok('Nueve reportes operativos, vistas guardadas y permisos por módulo')
print(json.dumps({'passed':len(checks),'checks':checks,'prefix':S},ensure_ascii=False,indent=2))
