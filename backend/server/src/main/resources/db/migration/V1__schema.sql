CREATE TABLE staff_user (
 id uuid PRIMARY KEY, username varchar(80) NOT NULL UNIQUE, display_name varchar(180) NOT NULL,
 password_hash varchar(100) NOT NULL, active boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE staff_role (
 user_id uuid NOT NULL REFERENCES staff_user(id) ON DELETE CASCADE,
 role varchar(30) NOT NULL CHECK (role IN ('ADMIN','ANALYSIS','INVENTORY','LOANS','ACQUISITIONS','SERVICES','QUERY')),
 PRIMARY KEY(user_id,role)
);
CREATE TABLE auth_token (
 token_hash char(64) PRIMARY KEY, user_id uuid NOT NULL REFERENCES staff_user(id) ON DELETE CASCADE,
 expires_at timestamptz NOT NULL
);
CREATE INDEX token_expiry ON auth_token(expires_at);
CREATE TABLE audit_log (
 id bigserial PRIMARY KEY, occurred_at timestamptz NOT NULL DEFAULT now(),
 actor varchar(80) NOT NULL, action varchar(100) NOT NULL, target text NOT NULL
);
CREATE TABLE library (
 id uuid PRIMARY KEY, code varchar(30) NOT NULL UNIQUE, name varchar(200) NOT NULL
);
CREATE TABLE loan_policy (
 id integer PRIMARY KEY CHECK(id=1), loan_days integer NOT NULL CHECK(loan_days BETWEEN 1 AND 365),
 max_loans integer NOT NULL CHECK(max_loans BETWEEN 1 AND 100),
 max_renewals integer NOT NULL CHECK(max_renewals BETWEEN 0 AND 20),
 fine_per_day numeric(10,2) NOT NULL CHECK(fine_per_day>=0)
);
INSERT INTO loan_policy VALUES (1,14,5,2,2.00);
CREATE TABLE bf_authority (
 id uuid PRIMARY KEY, label varchar(500) NOT NULL, kind varchar(20) NOT NULL CHECK(kind IN ('PERSON','ORGANIZATION','TOPIC')),
 external_uri varchar(2000) NOT NULL DEFAULT '', version integer NOT NULL DEFAULT 0
);
CREATE INDEX authority_label ON bf_authority(lower(label));
CREATE TABLE bf_work (
 id uuid PRIMARY KEY, title varchar(1000) NOT NULL, subtitle varchar(1000) NOT NULL DEFAULT '',
 language varchar(3) NOT NULL DEFAULT 'spa', summary text NOT NULL DEFAULT '',
 classification varchar(120) NOT NULL DEFAULT '', classification_scheme varchar(10) NOT NULL DEFAULT 'DDC' CHECK(classification_scheme IN ('DDC','LCC','LOCAL')),
 status varchar(20) NOT NULL DEFAULT 'DRAFT' CHECK(status IN ('DRAFT','PUBLISHED','WITHDRAWN')),
 version integer NOT NULL DEFAULT 0, updated_at timestamptz NOT NULL DEFAULT now(),
 search_vector tsvector NOT NULL DEFAULT ''
);
CREATE INDEX work_search ON bf_work USING gin(search_vector);
CREATE TABLE bf_contribution (
 work_id uuid NOT NULL REFERENCES bf_work(id), authority_id uuid NOT NULL REFERENCES bf_authority(id),
 role varchar(3) NOT NULL DEFAULT 'aut', PRIMARY KEY(work_id,authority_id,role)
);
CREATE TABLE bf_subject (
 work_id uuid NOT NULL REFERENCES bf_work(id), authority_id uuid NOT NULL REFERENCES bf_authority(id), PRIMARY KEY(work_id,authority_id)
);
CREATE TABLE bf_instance (
 id uuid PRIMARY KEY, work_id uuid NOT NULL REFERENCES bf_work(id), title varchar(1000) NOT NULL,
 isbn varchar(30) NOT NULL DEFAULT '', publisher varchar(500) NOT NULL DEFAULT '', publication_place varchar(300) NOT NULL DEFAULT '',
 publication_year integer CHECK(publication_year BETWEEN 1 AND 9999), edition varchar(300) NOT NULL DEFAULT '',
 extent varchar(300) NOT NULL DEFAULT '', carrier varchar(20) NOT NULL DEFAULT 'volume' CHECK(carrier IN ('volume','online','audio','video')),
 version integer NOT NULL DEFAULT 0
);
CREATE INDEX instance_work ON bf_instance(work_id);
CREATE INDEX instance_isbn ON bf_instance(isbn);
CREATE TABLE bf_item (
 id uuid PRIMARY KEY, instance_id uuid NOT NULL REFERENCES bf_instance(id), library_id uuid NOT NULL REFERENCES library(id),
 barcode varchar(100) NOT NULL UNIQUE, shelfmark varchar(150) NOT NULL DEFAULT '',
 status varchar(20) NOT NULL DEFAULT 'AVAILABLE' CHECK(status IN ('AVAILABLE','ON_LOAN','REPAIR','LOST','WITHDRAWN')),
 version integer NOT NULL DEFAULT 0, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX item_instance ON bf_item(instance_id);
CREATE INDEX item_library ON bf_item(library_id);
CREATE TABLE patron (
 id uuid PRIMARY KEY, card_number varchar(80) NOT NULL UNIQUE, full_name varchar(250) NOT NULL,
 email varchar(254) NOT NULL DEFAULT '', active boolean NOT NULL DEFAULT true, expires_on date NOT NULL,
 version integer NOT NULL DEFAULT 0
);
CREATE TABLE loan (
 id uuid PRIMARY KEY, item_id uuid NOT NULL REFERENCES bf_item(id), patron_id uuid NOT NULL REFERENCES patron(id),
 checked_out_at timestamptz NOT NULL DEFAULT now(), due_on date NOT NULL, returned_at timestamptz,
 renewals integer NOT NULL DEFAULT 0, fine_per_day numeric(10,2) NOT NULL, fine numeric(12,2) NOT NULL DEFAULT 0,
 fine_settled boolean NOT NULL DEFAULT false, fine_resolution varchar(20) NOT NULL DEFAULT '',
 staff_username varchar(80) NOT NULL
);
CREATE UNIQUE INDEX one_open_loan_per_item ON loan(item_id) WHERE returned_at IS NULL;
CREATE INDEX loans_patron ON loan(patron_id);
CREATE TABLE reservation (
 id uuid PRIMARY KEY, work_id uuid NOT NULL REFERENCES bf_work(id), patron_id uuid NOT NULL REFERENCES patron(id),
 created_at timestamptz NOT NULL DEFAULT now(), status varchar(20) NOT NULL DEFAULT 'WAITING' CHECK(status IN ('WAITING','FULFILLED','CANCELLED'))
);
CREATE UNIQUE INDEX one_waiting_reservation ON reservation(work_id,patron_id) WHERE status='WAITING';
CREATE INDEX reservation_queue ON reservation(work_id,created_at);
CREATE TABLE stocktake (
 id uuid PRIMARY KEY, library_id uuid NOT NULL REFERENCES library(id), name varchar(200) NOT NULL,
 status varchar(20) NOT NULL DEFAULT 'OPEN' CHECK(status IN ('OPEN','CLOSED')), created_at timestamptz NOT NULL DEFAULT now(), closed_at timestamptz
);
CREATE TABLE stocktake_entry (
 stocktake_id uuid NOT NULL REFERENCES stocktake(id), item_id uuid NOT NULL REFERENCES bf_item(id),
 expected_status varchar(20) NOT NULL, seen_at timestamptz, PRIMARY KEY(stocktake_id,item_id)
);
CREATE TABLE purchase_order (
 id uuid PRIMARY KEY, supplier varchar(300) NOT NULL, reference varchar(100) NOT NULL UNIQUE,
 library_id uuid NOT NULL REFERENCES library(id), instance_id uuid NOT NULL REFERENCES bf_instance(id),
 quantity integer NOT NULL CHECK(quantity BETWEEN 1 AND 1000), received integer NOT NULL DEFAULT 0,
 unit_price numeric(12,2) NOT NULL CHECK(unit_price>=0), currency varchar(3) NOT NULL DEFAULT 'MXN',
 status varchar(20) NOT NULL DEFAULT 'ORDERED' CHECK(status IN ('ORDERED','PARTIAL','RECEIVED','CANCELLED')),
 created_at timestamptz NOT NULL DEFAULT now(), CHECK(received<=quantity)
);
CREATE TABLE library_service (
 id uuid PRIMARY KEY, library_id uuid NOT NULL REFERENCES library(id),
 kind varchar(40) NOT NULL CHECK(kind IN ('VISIT','REFERENCE','COMPUTER','ROOM')),
 quantity integer NOT NULL CHECK(quantity BETWEEN 1 AND 10000), service_on date NOT NULL,
 notes varchar(1000) NOT NULL DEFAULT '', staff_username varchar(80) NOT NULL
);
CREATE TABLE rdf_outbox (work_id uuid PRIMARY KEY REFERENCES bf_work(id), queued_at timestamptz NOT NULL DEFAULT now());
CREATE OR REPLACE FUNCTION refresh_work_search(wid uuid) RETURNS void LANGUAGE sql AS $$
 UPDATE bf_work w SET search_vector=
 setweight(to_tsvector('spanish',w.title||' '||w.subtitle),'A') ||
 setweight(to_tsvector('spanish',coalesce((SELECT string_agg(a.label,' ') FROM bf_contribution c JOIN bf_authority a ON a.id=c.authority_id WHERE c.work_id=wid),'')),'A') ||
 setweight(to_tsvector('spanish',coalesce((SELECT string_agg(a.label,' ') FROM bf_subject s JOIN bf_authority a ON a.id=s.authority_id WHERE s.work_id=wid),'')),'B') ||
 setweight(to_tsvector('spanish',w.summary),'C')
 WHERE w.id=wid;
$$;
