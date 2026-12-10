export interface Field {
  key: string;
  label: string;
  type?: string;
  path?: string;
  valueKey?: string;
  values?: any[];
  required?: boolean;
  default?: any;
  min?: number;
  limit?: number;
  max?: number;
  step?: string;
}
export interface Operation {
  id: string;
  name: string;
  path: string;
  list?: string;
  fields?: Field[];
  columns?: string[];
  help?: string;
  submit?: string;
  actions?: any[];
  download?: string;
  upload?: boolean;
}
const text = (key: string, label: string, required = true): Field => ({
  key,
  label,
  required,
});
const select = (
  key: string,
  label: string,
  path: string,
  required = true,
): Field => ({ key, label, type: "select", path, required });
const choice = (key: string, label: string, values: string[]): Field => ({
  key,
  label,
  type: "select",
  values,
  required: true,
  default: values[0],
});
const lookup = (key: string, label: string, path: string): Field => ({
  key,
  label,
  type: "lookup",
  path,
  required: true,
});
const num = (key: string, label: string, min = 0, def = 1): Field => ({
  key,
  label,
  type: "number",
  required: true,
  min,
  default: def,
});
const date = (key: string, label: string): Field => ({
  key,
  label,
  type: "date",
  required: true,
});
const memo = (key: string, label: string): Field => ({
  key,
  label,
  type: "textarea",
});
const codes: Field = {
  key: "barcodes",
  label: "Códigos de adquisición · uno por línea",
  type: "lines",
  required: true,
};
const lib = () => select("libraryId", "Biblioteca", "/reference/libraries");
const work = (key = "workId", label = "Obra") =>
  lookup(key, label, "/reference/v2/works");
const edition = () =>
  lookup("instanceId", "Edición del catálogo", "/reference/instances");
const reader = (key = "patronId") =>
  lookup(key, "Lector", "/reference/v2/patrons");
const fund = () =>
  select("fundId", "Partida presupuestal", "/acquisitions/finance/funds");
const supplier = () =>
  select("supplierId", "Proveedor", "/acquisitions/finance/suppliers");
const material = () =>
  choice("material", "Material", [
    "BOOK",
    "SERIAL",
    "THESIS",
    "MAP",
    "AUDIO",
    "VIDEO",
    "COMPUTER",
    "OTHER",
  ]);
const serial: Operation[] = [
  {
    id: "subscriptions",
    name: "Suscripciones de revistas",
    path: "/catalog/serials/subscriptions",
    list: "/catalog/serials/subscriptions",
    fields: [
      edition(),
      date("startsOn", "Inicio"),
      date("endsOn", "Vencimiento"),
      text("frequency", "Periodicidad"),
      text("reference", "Referencia", false),
    ],
    columns: ["title", "startsOn", "endsOn", "frequency", "reference"],
  },
  {
    id: "issues",
    name: "Fascículos esperados y retrasos",
    path: "/catalog/serials/issues",
    list: "/catalog/serials/issues",
    fields: [
      select("subscriptionId", "Suscripción", "/catalog/serials/subscriptions"),
      text("label", "Número / volumen"),
      date("expectedOn", "Fecha esperada"),
    ],
    columns: ["title", "label", "expectedOn", "receivedOn", "delayed"],
  },
  {
    id: "receive-issue",
    name: "Recibir fascículo",
    path: "/catalog/serials/issues/{targetId}/receive",
    fields: [
      select("targetId", "Fascículo", "/catalog/serials/issues"),
      lib(),
      text("barcode", "Número de adquisición"),
      text("shelfmark", "Signatura", false),
    ],
    submit: "Recibir fascículo",
  },
];
const labels: Operation = {
  id: "labels",
  name: "Imprimir etiquetas y códigos de barras",
  path: "/print/labels",
  fields: [codes],
  download: "etiquetas.html",
  submit: "Generar etiquetas",
  help: "Hoja carta, distribución de tres columnas. Descargue el documento y use Imprimir en el navegador.",
};
export const OPERATIONS: Record<string, Operation[]> = {
  analisis: [
    {
      id: "tasks",
      name: "Recepción y asignación a analistas",
      path: "/catalog/workflow/tasks",
      list: "/catalog/workflow/tasks",
      fields: [
        lookup("itemId", "Ejemplar", "/reference/v2/items"),
        {
          ...select("assignee", "Analista", "/reference/v2/analysts"),
          valueKey: "username",
        },
        memo("notes", "Observaciones"),
      ],
      columns: ["barcode", "title", "assignee", "status"],
      actions: [
        {
          label: "Catalogado",
          path: "/catalog/workflow/tasks/{id}/status",
          body: { status: "CATALOGUED" },
        },
        {
          label: "Etiquetado",
          path: "/catalog/workflow/tasks/{id}/status",
          body: { status: "LABELED" },
        },
        {
          label: "Enviar a biblioteca",
          path: "/catalog/workflow/tasks/{id}/status",
          body: { status: "DISPATCHED" },
        },
      ],
    },
    {
      id: "reassign",
      name: "Asignar o reasignar una recepción",
      path: "/catalog/workflow/tasks/{targetId}/status",
      fields: [
        select("targetId", "Recepción", "/catalog/workflow/tasks"),
        {
          ...select("assignee", "Analista", "/reference/v2/analysts"),
          valueKey: "username",
        },
        { ...choice("status", "Acción", ["ASSIGNED", "CANCELLED"]) },
      ],
      submit: "Actualizar asignación",
    },
    {
      id: "extensions",
      name: "Materiales, series y fichas analíticas",
      path: "/catalog/workflow/extensions",
      list: "/catalog/workflow/extensions",
      fields: [
        work(),
        material(),
        text("series", "Serie", false),
        text("issn", "ISSN", false),
        {
          ...work("parentWorkId", "Obra que contiene esta parte"),
          required: false,
        },
        memo("notes", "Notas"),
      ],
      columns: ["title", "material", "series", "issn", "notes"],
    },
    {
      id: "templates",
      name: "Plantillas de captura",
      path: "/catalog/workflow/templates",
      list: "/catalog/workflow/templates",
      fields: [
        text("name", "Nombre de plantilla"),
        material(),
        { ...text("language", "Idioma ISO 639-2"), default: "spa" },
        choice("classificationScheme", "Clasificación", [
          "DDC",
          "LCC",
          "LOCAL",
        ]),
        memo("notes", "Instrucciones de captura"),
      ],
    },
    {
      id: "merge",
      name: "Unificar autoridades duplicadas",
      path: "/catalog/workflow/merge-authorities",
      fields: [
        lookup(
          "sourceId",
          "Autoridad que se unificará",
          "/catalog/authorities",
        ),
        lookup("targetId", "Autoridad que se conserva", "/catalog/authorities"),
      ],
      submit: "Unificar autoridades",
      help: "Las relaciones se trasladan a la autoridad que se conserva. Solo admite autoridades del mismo tipo.",
    },
    {
      id: "marc-import",
      name: "Importar MARC21 / ISO-2709 / MARCXML",
      path: "/catalog/exchange/import",
      fields: [memo("file", "Archivo de intercambio")],
      upload: true,
      submit: "Importar registros",
      help: "Hasta 500 registros y 5 MiB. Conserva el registro fuente y crea borradores BIBFRAME para revisión; omite ISBN ya presentes.",
    },
    {
      id: "marc-export",
      name: "Exportar registro MARC21",
      path: "/catalog/exchange/{targetId}",
      fields: [
        work("targetId", "Obra"),
        choice("format", "Formato", ["marc", "xml"]),
      ],
      download: "registro-marc.dat",
      submit: "Exportar registro",
    },
    {
      id: "reindex",
      name: "Reconstruir índices del catálogo",
      path: "/catalog/workflow/reindex",
      fields: [],
      submit: "Reconstruir índices",
    },
    labels,
    ...serial,
  ],
  adquisiciones: [
    {
      id: "suppliers",
      name: "Proveedores",
      path: "/acquisitions/finance/suppliers",
      list: "/acquisitions/finance/suppliers",
      fields: [
        text("name", "Nombre"),
        text("taxId", "Identificación fiscal", false),
        { ...text("email", "Correo", false), type: "email" },
        text("phone", "Teléfono", false),
        { key: "active", label: "Activo", type: "checkbox", default: true },
      ],
    },
    {
      id: "funds",
      name: "Fuentes de financiamiento y partidas",
      path: "/acquisitions/finance/funds",
      list: "/acquisitions/finance/funds",
      fields: [
        select(
          "parentId",
          "Fuente de financiamiento (opcional)",
          "/acquisitions/finance/funds",
          false,
        ),
        text("name", "Nombre"),
        text("department", "Escuela / área", false),
        num("amount", "Monto asignado", 0.01, 1000),
        choice("currency", "Moneda", ["MXN", "USD", "EUR"]),
        date("startsOn", "Inicio"),
        date("endsOn", "Fin"),
      ],
      columns: [
        "name",
        "department",
        "amount",
        "currency",
        "allocated",
        "committed",
        "endsOn",
      ],
    },
    {
      id: "requests",
      name: "Solicitudes de compra",
      path: "/acquisitions/finance/requests",
      list: "/acquisitions/finance/requests",
      fields: [
        fund(),
        edition(),
        lib(),
        num("quantity", "Ejemplares", 1),
        text("reason", "Justificación", false),
      ],
      columns: ["title", "fund", "quantity", "status", "reason"],
    },
    {
      id: "quotes",
      name: "Cotizaciones y cuadro comparativo",
      path: "/acquisitions/finance/quotes",
      list: "/acquisitions/finance/quotes",
      fields: [
        select("requestId", "Solicitud", "/acquisitions/finance/requests"),
        supplier(),
        num("unitPrice", "Precio unitario", 0),
        num("leadDays", "Días para entrega", 0),
        date("validUntil", "Válida hasta"),
      ],
      columns: [
        "title",
        "supplier",
        "unitPrice",
        "total",
        "leadDays",
        "validUntil",
      ],
    },
    {
      id: "award",
      name: "Adjudicar pedido",
      path: "/acquisitions/finance/requests/{targetId}/award",
      fields: [
        select("targetId", "Solicitud", "/acquisitions/finance/requests"),
        select(
          "quotationId",
          "Cotización (vacío: menor precio vigente)",
          "/acquisitions/finance/quotes",
          false,
        ),
        text("reference", "Referencia del pedido"),
      ],
      help: "El servidor valida vigencia y saldo, elige proveedor y reserva el presupuesto.",
      submit: "Generar pedido",
    },
    {
      id: "invoices",
      name: "Control de facturas",
      path: "/acquisitions/finance/invoices",
      list: "/acquisitions/finance/invoices",
      fields: [
        select("orderId", "Pedido", "/acquisitions/orders"),
        text("folio", "Folio de factura"),
        date("issuedOn", "Fecha de emisión"),
        num("amount", "Importe", 0.01),
      ],
      columns: [
        "folio",
        "reference",
        "supplier",
        "amount",
        "paid",
        "credited",
        "currency",
      ],
    },
    {
      id: "payments",
      name: "Pagos y notas de crédito",
      path: "/acquisitions/finance/entries",
      list: "/acquisitions/finance/entries",
      fields: [
        select("invoiceId", "Factura", "/acquisitions/finance/invoices"),
        choice("kind", "Movimiento", ["PAYMENT", "CREDIT"]),
        num("amount", "Importe", 0.01),
        text("reference", "Referencia del comprobante"),
      ],
      help: "Registro contable de operaciones realizadas. No ejecuta transferencias bancarias.",
    },
    {
      id: "donations",
      name: "Recepción de donaciones",
      path: "/acquisitions/finance/donations",
      list: "/acquisitions/finance/donations",
      fields: [
        text("donor", "Institución donante"),
        edition(),
        lib(),
        date("receivedOn", "Fecha de recepción"),
        codes,
        memo("notes", "Observaciones"),
      ],
      columns: ["donor", "title", "quantity", "receivedOn", "notes"],
    },
    ...serial,
  ],
  inventario: [
    {
      id: "batch",
      name: "Traslados, colecciones y bajas por lote",
      path: "/inventory/workflow/batch",
      fields: [
        codes,
        lib(),
        choice("status", "Estado", [
          "AVAILABLE",
          "REPAIR",
          "LOST",
          "WITHDRAWN",
        ]),
        select(
          "collectionId",
          "Colección",
          "/reference/v2?kind=COLLECTION",
          false,
        ),
        select("schoolId", "Escuela", "/reference/v2?kind=SCHOOL", false),
        text("reason", "Motivo del movimiento"),
      ],
      list: "/inventory/workflow/movements",
      columns: [
        "barcode",
        "origin",
        "destination",
        "fromStatus",
        "toStatus",
        "reason",
        "actor",
      ],
      help: "Se procesa el lote completo. Si algún ejemplar está prestado o no existe, se revierte toda la operación.",
    },
    {
      id: "filtered-stock",
      name: "Iniciar inventario por colección y material",
      path: "/inventory/workflow/stocktakes",
      list: "/inventory/stocktakes",
      fields: [
        lib(),
        text("name", "Nombre del inventario"),
        select(
          "collectionId",
          "Colección",
          "/reference/v2?kind=COLLECTION",
          false,
        ),
        select("schoolId", "Escuela", "/reference/v2?kind=SCHOOL", false),
        { ...material(), required: false, default: null },
        text("shelfPrefix", "Prefijo de signatura", false),
      ],
      columns: ["name", "libraryName", "status", "createdAt"],
      actions: [
        {
          label: "Cancelar inventario",
          path: "/inventory/workflow/stocktakes/{id}/cancel",
        },
      ],
    },
    {
      id: "stage",
      name: "Captura temporal de inventario",
      path: "/inventory/workflow/stocktakes/{targetId}/stage",
      fields: [
        select("targetId", "Inventario", "/inventory/stocktakes"),
        codes,
      ],
      help: "La lista temporal se conserva en el servidor para el usuario que captura.",
      submit: "Guardar captura temporal",
    },
    {
      id: "commit-stage",
      name: "Confirmar captura temporal",
      path: "/inventory/workflow/stocktakes/{targetId}/commit",
      fields: [select("targetId", "Inventario", "/inventory/stocktakes")],
      submit: "Aplicar capturas al inventario",
    },
    labels,
  ],
  prestamos: [
    {
      id: "reader-import",
      name: "Importación masiva de lectores",
      path: "/circulation/import/patrons",
      fields: [memo("file", "Archivo CSV UTF-8")],
      upload: true,
      submit: "Importar lectores",
      help: "Columnas: cardNumber,fullName,email,active,expiresOn. Actualiza por número de credencial y revierte todo el lote si hay errores.",
    },
    {
      id: "photo-import",
      name: "Fotografía de lector",
      path: "/circulation/import/photos/{targetId}",
      fields: [reader("targetId"), memo("file", "Fotografía PNG o JPEG")],
      upload: true,
      submit: "Guardar fotografía",
    },
    {
      id: "profiles",
      name: "Grupos y políticas de préstamo",
      path: "/circulation/rules/profiles",
      list: "/circulation/rules/profiles",
      fields: [
        text("name", "Grupo de lectores"),
        num("loanDays", "Días de préstamo", 1, 14),
        num("maxLoans", "Máximo de préstamos", 1, 5),
        num("maxRenewals", "Renovaciones", 0, 2),
        num("finePerDay", "Multa diaria", 0, 2),
      ],
    },
    {
      id: "membership",
      name: "Asignar grupo, escuela y carrera",
      path: "/circulation/rules/memberships",
      fields: [
        reader(),
        select("profileId", "Grupo", "/circulation/rules/profiles", false),
        select("schoolId", "Escuela", "/reference/v2?kind=SCHOOL", false),
        select("programId", "Carrera", "/reference/v2?kind=PROGRAM", false),
      ],
    },
    {
      id: "calendar",
      name: "Calendario de días sin servicio",
      path: "/circulation/rules/calendar",
      list: "/circulation/rules/calendar",
      fields: [lib(), date("day", "Fecha"), text("reason", "Motivo")],
      columns: ["library", "day", "reason"],
      help: "Los vencimientos avanzan al siguiente día abierto. Estos días se excluyen del cálculo de multas.",
    },
    {
      id: "restrictions",
      name: "Restricciones temporales de préstamo",
      path: "/circulation/rules/restrictions",
      list: "/circulation/rules/restrictions",
      fields: [
        { ...lib(), required: false },
        { ...work(), required: false },
        date("startsOn", "Desde"),
        date("endsOn", "Hasta"),
        text("reason", "Motivo"),
      ],
      columns: ["title", "library", "startsOn", "endsOn", "reason"],
    },
    {
      id: "special",
      name: "Préstamo en sala e interbibliotecario",
      path: "/circulation/rules/special-loans",
      fields: [
        reader(),
        text("barcode", "Número de adquisición"),
        choice("kind", "Modalidad", ["ROOM", "INTERLIBRARY"]),
        text("partner", "Institución receptora", false),
      ],
      submit: "Registrar préstamo",
    },
    {
      id: "certificate",
      name: "Expedir constancia de no adeudo",
      path: "/circulation/rules/certificates/{targetId}",
      list: "/circulation/rules/certificates",
      fields: [reader("targetId")],
      columns: ["fullName", "cardNumber", "issuedAt", "actor"],
      actions: [
        {
          label: "Descargar constancia",
          path: "/circulation/print/certificate/{id}",
          download: "constancia.html",
        },
      ],
      submit: "Validar adeudos y expedir",
    },
    {
      id: "card",
      name: "Imprimir credencial",
      path: "/circulation/print/card/{targetId}",
      fields: [reader("targetId")],
      download: "credencial.html",
      submit: "Generar credencial",
    },
    {
      id: "alerts",
      name: "Alertas por vencimientos y multas",
      path: "/circulation/rules/notifications/overdue",
      list: "/circulation/rules/notifications",
      fields: [],
      columns: ["fullName", "subject", "status", "createdAt", "sentAt"],
      submit: "Preparar avisos",
      help: "Genera hasta un aviso por lector al día. El envío requiere la configuración SMTP del servidor.",
    },
  ],
  servicios: [
    {
      id: "resources",
      name: "Catálogo de salas, computadoras y equipos",
      path: "/services/facilities/resources",
      list: "/services/facilities/resources",
      fields: [
        lib(),
        text("name", "Nombre del recurso"),
        choice("kind", "Tipo", ["ROOM", "COMPUTER", "EQUIPMENT"]),
        { key: "active", label: "Activo", type: "checkbox", default: true },
      ],
    },
    {
      id: "bookings",
      name: "Reservas y préstamo de espacios o equipos",
      path: "/services/facilities/bookings",
      list: "/services/facilities/bookings",
      fields: [
        select("resourceId", "Recurso", "/services/facilities/resources"),
        reader(),
        {
          key: "startsAt",
          label: "Inicio",
          type: "datetime-local",
          required: true,
        },
        { key: "endsAt", label: "Fin", type: "datetime-local", required: true },
        memo("notes", "Observaciones"),
      ],
      columns: ["resource", "fullName", "startsAt", "endsAt", "status"],
      actions: [
        {
          label: "Iniciar uso",
          path: "/services/facilities/bookings/{id}/status",
          body: { status: "ACTIVE" },
        },
        {
          label: "Terminar uso",
          path: "/services/facilities/bookings/{id}/status",
          body: { status: "FINISHED" },
        },
        {
          label: "Cancelar",
          path: "/services/facilities/bookings/{id}/status",
          body: { status: "CANCELLED" },
        },
      ],
    },
  ],
  administracion: [
    {
      id: "backups",
      name: "Respaldos del servidor y repositorio",
      path: "/admin/backups",
      list: "/admin/backups",
      fields: [],
      columns: ["status", "createdAt", "completedAt", "byteSize", "message"],
      submit: "Solicitar respaldo",
      help: "Incluye PostgreSQL y todas las versiones de archivos. Actualice la lista para consultar el resultado.",
      actions: [
        {
          label: "Descargar respaldo",
          path: "/admin/backups/{id}",
          download: "respaldo-biblioframe.zip",
        },
      ],
    },
    {
      id: "reference",
      name: "Escuelas, carreras, colecciones y entidades",
      path: "/admin/reference",
      list: "/admin/reference",
      fields: [
        choice("kind", "Catálogo", [
          "SCHOOL",
          "PROGRAM",
          "COLLECTION",
          "PUBLISHER",
          "DONOR",
        ]),
        text("code", "Clave"),
        text("name", "Nombre"),
        { ...lib(), required: false },
        select("parentId", "Entidad superior", "/reference/v2", false),
        { key: "active", label: "Activo", type: "checkbox", default: true },
      ],
      columns: ["kind", "code", "name", "active"],
    },
    {
      id: "pages",
      name: "Nuestra biblioteca: contenido público",
      path: "/admin/content/pages",
      list: "/admin/content/pages",
      fields: [
        choice("section", "Sección", ["ABOUT", "SERVICES", "STAFF", "NEWS"]),
        text("title", "Título"),
        { ...memo("body", "Contenido"), required: true },
      ],
      columns: ["section", "title", "body"],
    },
    {
      id: "suggestions",
      name: "Buzón de sugerencias",
      path: "/admin/content/suggestions",
      list: "/admin/content/suggestions",
      columns: ["body", "email", "status", "createdAt"],
      actions: [
        {
          label: "Revisada",
          path: "/admin/content/suggestions/{id}/status",
          body: { status: "REVIEWED" },
        },
        {
          label: "Cerrar",
          path: "/admin/content/suggestions/{id}/status",
          body: { status: "CLOSED" },
        },
      ],
    },
  ],
};
