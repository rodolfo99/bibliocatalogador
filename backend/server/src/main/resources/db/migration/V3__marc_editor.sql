CREATE TABLE marc_edit (
 work_id uuid PRIMARY KEY REFERENCES bf_work(id) ON DELETE CASCADE,
 instance_id uuid REFERENCES bf_instance(id),
 record_data bytea NOT NULL,
 catalog_base bytea NOT NULL,
 revision integer NOT NULL
);
ALTER TABLE bf_instance ADD COLUMN responsibility_statement text NOT NULL DEFAULT '';

-- Existing named RDF graphs gain the new Work identifier when the outbox is processed.
INSERT INTO rdf_outbox(work_id)
SELECT work_id FROM catalog_extension WHERE issn <> ''
ON CONFLICT(work_id) DO NOTHING;
