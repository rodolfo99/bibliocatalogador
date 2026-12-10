#!/usr/bin/env python3
"""Prueba de aceptación MARC. Requiere BF_URL y ADMIN_PASSWORD en un servidor de prueba."""
import copy
import json
import os
import uuid
import urllib.error
import urllib.request
from xml.etree import ElementTree as ET

api = os.environ.get("BF_URL", "http://localhost:8080").rstrip("/") + "/api"
token = ""
uid = uuid.uuid4().hex[:10]
ns = {"m": "http://www.loc.gov/MARC21/slim"}

def request(method, path, data=None, *, status=200, auth=True, mime="application/json", raw=False):
    headers = {"Content-Type": mime}
    if auth and token:
        headers["Authorization"] = "Bearer " + token
    if data is not None and not isinstance(data, bytes):
        data = json.dumps(data).encode()
    req = urllib.request.Request(api + path, data=data, headers=headers, method=method)
    try:
        response = urllib.request.urlopen(req, timeout=20)
    except urllib.error.HTTPError as exc:
        response = exc
    with response:
        payload = response.read()
        assert response.status == status, (method, path, response.status, payload[:400])
    return payload if raw else json.loads(payload) if payload else None

def upload(data):
    boundary = uuid.uuid4().hex
    body = (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="prueba"\r\n'
            'Content-Type: application/octet-stream\r\n\r\n').encode() + data + f'\r\n--{boundary}--\r\n'.encode()
    response = request("POST", "/catalog/exchange/import?skipDuplicateIsbn=false", body,
                       mime="multipart/form-data; boundary=" + boundary)
    return response["imported"][0]["id"]

def first(document, tag):
    return next(f for f in document["fields"] if f["tag"] == tag)

token = request("POST", "/auth/login", {"username": os.environ.get("ADMIN_USER", "admin"),
                                        "password": os.environ["ADMIN_PASSWORD"]})["token"]
xml = f'''<record xmlns="{ns['m']}"><leader>00000nam a2200000 a 4500</leader>
<controlfield tag="001">UCOL-{uid}</controlfield><controlfield tag="008">{' ' * 40}</controlfield>
<datafield tag="020" ind1=" " ind2=" "><subfield code="a">ISBN-{uid}</subfield><subfield code="q">rústica</subfield></datafield>
<datafield tag="100" ind1="1" ind2=" "><subfield code="a">Pérez, María</subfield><subfield code="d">1970-</subfield><subfield code="4">edt</subfield></datafield>
<datafield tag="245" ind1="1" ind2="3"><subfield code="a">La biblioteca {uid}</subfield><subfield code="c">María Pérez</subfield></datafield>
<datafield tag="264" ind1=" " ind2="1"><subfield code="b">Colima</subfield><subfield code="c">[2020]</subfield></datafield>
<datafield tag="650" ind1=" " ind2="7"><subfield code="a">Bibliotecas</subfield><subfield code="x">Historia</subfield><subfield code="2">local</subfield></datafield>
<datafield tag="999" ind1=" " ind2="9"><subfield code="a">α</subfield><subfield code="a">ñ</subfield></datafield>
<datafield tag="999" ind1=" " ind2=" "><subfield code="z">Archivo local</subfield></datafield></record>'''
wid = upload(xml.encode())
path = "/catalog/exchange/" + wid
view = request("GET", path + "/record")
request("GET", path + "/record", status=401, auth=False)
before = copy.deepcopy(view)
marc = view["record"]
assert first(marc, "001")["value"] == "UCOL-" + uid
assert first(marc, "008")["value"] == " " * 40
title = first(marc, "245")
assert (title["ind1"], title["ind2"]) == ("1", "3")
title["subfields"][0]["value"] = "Título corregido " + uid
title["subfields"].insert(1, {"code": "b", "value": "una historia"})
first(marc, "999")["subfields"].reverse()
first(marc, "650")["subfields"].append({"code": "x", "value": "México"})
view = request("PUT", path + "/record", view)
assert view["record"]["fields"] == marc["fields"]
request("PUT", path + "/record", before, status=409)
print("OK · Edición atómica, versión, UTF-8, controles, indicadores, repeticiones y orden")
record = request("GET", "/catalog/works/" + wid)
assert record["title"] == title["subfields"][0]["value"] and record["subtitle"] == "una historia"
assert record["status"] == "DRAFT" and record["contributions"][0]["role"] == "edt"
record.update(title="Edición sencilla " + uid, status="PUBLISHED",
              subjects=[a["id"] for a in record["subjects"]],
              contributions=[{"authorityId": a["authorityId"], "role": a["role"]} for a in record["contributions"]])
request("PUT", "/catalog/works/" + wid, record)
view = request("GET", path + "/record")
expected = view["record"]["fields"]
assert first(view["record"], "245")["subfields"][-1]["code"] == "c"
assert first(view["record"], "245")["subfields"][0]["value"] == title["subfields"][0]["value"]
assert first(view["record"], "240")["subfields"][0]["value"] == record["title"]
assert request("GET", "/public/catalog/" + wid, auth=False)["title"] == record["title"]
binary = request("GET", path, raw=True)
assert len(binary) == int(binary[:5]) and binary[-1:] == b"\x1d" and binary[9:10] == b"a"
marcxml = request("GET", path + "?format=xml", raw=True)
root = ET.fromstring(marcxml)
assert [e.text for e in root.findall(".//m:datafield[@tag='999']/m:subfield", ns)] == ["ñ", "α", "Archivo local"]
for data in (binary, marcxml):
    again = upload(data)
    assert request("GET", "/catalog/exchange/" + again + "/record")["record"]["fields"] == expected
print("OK · Integración con ficha y OPAC, exportación y reimportación en ambos formatos")
# The native model keeps the Work, both Instances, and a physical Item distinct.
e1 = record["instances"][0]
assert e1["responsibilityStatement"] == "María Pérez"
e2 = request("POST","/catalog/instances",{"workId":wid,"title":"Edición electrónica "+uid,"isbn":"B-"+uid,
    "publisher":"Editorial", "publicationPlace":"Colima", "publicationYear":2026,"edition":"Segunda",
    "extent":"1 recurso", "carrier":"online","version":0,"responsibilityStatement":"Otra traductora"})
edition_xml=ET.fromstring(request("GET",path+"?format=xml&instanceId="+e2["id"],raw=True))
assert edition_xml.find(".//m:datafield[@tag='245']/m:subfield[@code='a']",ns).text==e2["title"]
assert edition_xml.find(".//m:datafield[@tag='245']/m:subfield[@code='c']",ns).text=="Otra traductora"
assert edition_xml.find(".//m:datafield[@tag='999']",ns) is None
assert request("GET",path+"/record")["instanceId"]==e1["id"]
library=request("GET","/reference/libraries")[0]
item=request("POST","/inventory/items",{"instanceId":e1["id"],"libraryId":library["id"],"barcode":"BF-"+uid,"shelfmark":"QA"})
rdf=ET.fromstring(request("GET","/catalog/works/"+wid+"/rdf?format=rdfxml",raw=True))
bf="{http://id.loc.gov/ontologies/bibframe/}"
assert {x.text for x in rdf.iter(bf+"responsibilityStatement")}=={"María Pérez","Otra traductora"}
assert {e2["title"],record["title"]}.issubset({x.text for x in rdf.iter(bf+"mainTitle")})
assert len(list(rdf.iter(bf+"hasInstance")))==2 and len(list(rdf.iter(bf+"itemOf")))==1
assert request("GET","/catalog/works/"+wid+"/validate")["conforms"]
print("OK · Dos instancias, responsabilidad, ejemplar físico, grafo RDF y validación SHACL")
for tag, modify in [
    ("008", lambda f: f.update(value="corto")),
    ("245", lambda f: f.update(ind2="12")),
    ("245", lambda f: f["subfields"][0].update(value="")),
    ("999", lambda f: f["subfields"][0].update(code="XX")),
    ("999", lambda f: f["subfields"][0].update(value="Texto\x1freservado")),
    ("999", lambda f: f["subfields"][0].update(value="ñ" * 6000)),
]:
    bad = copy.deepcopy(view)
    modify(first(bad["record"],tag))
    request("PUT", path+"/record", bad, status=400)
assert request("GET",path+"/record") == view
print("OK · Seis entradas inválidas rechazadas sin cambios parciales")
