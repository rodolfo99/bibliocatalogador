package org.biblioframe.repository;

import static org.biblioframe.core.Db.p;

import jakarta.validation.constraints.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.*;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.*;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class RepositoryService {
  private final Db db;
  private final Path root;

  public RepositoryService(Db db, @Value("${app.repository-directory}") String directory)
      throws IOException {
    this.db = db;
    root = Path.of(directory).toAbsolutePath().normalize();
    Files.createDirectories(root);
  }

  public record Deposit(
      @NotNull UUID collectionId,
      UUID workId,
      @NotBlank @Size(max = 1000) String title,
      @NotBlank @Size(max = 1000) String creator,
      @NotBlank @Size(max = 20000) String description,
      @NotNull @Pattern(regexp = "[a-z]{3}") String language,
      @Size(max = 2000) String keywords,
      @Size(max = 300) String license,
      @NotNull @Pattern(regexp = "PUBLIC|RESTRICTED|EMBARGO") String access,
      LocalDate embargoUntil,
      @Min(0) int version) {}

  public boolean permission(UUID collection, String required) {
    if (Actor.role("ADMIN")) return true;
    if (!Actor.role("REPOSITORY") && !Actor.role("REPOSITORY_REVIEW")) return false;
    var rows =
        db.list(
            "SELECT m.permission FROM repository_member m JOIN staff_user u ON u.id=m.user_id WHERE"
                + " m.collection_id=:c AND u.username=:u AND u.active",
            p("c", collection, "u", Actor.name()));
    if (rows.isEmpty()) return false;
    String actual = rows.getFirst().get("permission").toString();
    return required.equals("READ")
        || required.equals("DEPOSIT") && (actual.equals("DEPOSIT") || actual.equals("REVIEW"))
        || required.equals("REVIEW") && actual.equals("REVIEW") && Actor.role("REPOSITORY_REVIEW");
  }

  public Map<String, Object> row(UUID id, boolean lock) {
    return db.one(
        "SELECT * FROM repository_deposit WHERE id=:id" + (lock ? " FOR UPDATE" : ""), p("id", id));
  }

  private void readable(Map<String, Object> r) {
    Actor.allowed(permission(Db.uuid(r.get("collectionId")), "READ"));
  }

  private void editable(Map<String, Object> r) {
    Actor.allowed(
        Actor.role("ADMIN")
            || permission(Db.uuid(r.get("collectionId")), "DEPOSIT")
                && r.get("owner").equals(Actor.name()));
  }

  public List<Map<String, Object>> collections() {
    return db.list(
        "SELECT c.* FROM repository_collection c WHERE :admin OR EXISTS(SELECT 1 FROM"
            + " repository_member m JOIN staff_user u ON u.id=m.user_id WHERE m.collection_id=c.id"
            + " AND u.username=:u) ORDER BY name",
        p("admin", Actor.role("ADMIN"), "u", Actor.name()));
  }

  public Map<String, Object> list(String q, int page) {
    String from =
        " FROM repository_deposit d WHERE (:admin OR EXISTS(SELECT 1 FROM repository_member m JOIN"
            + " staff_user u ON u.id=m.user_id WHERE m.collection_id=d.collection_id AND"
            + " u.username=:u)) AND (d.title ILIKE :q OR d.creator ILIKE :q)";
    return db.page(
        "SELECT d.*" + from + " ORDER BY updated_at DESC",
        "SELECT count(*)" + from,
        p("admin", Actor.role("ADMIN"), "u", Actor.name(), "q", "%" + q + "%"),
        page,
        20);
  }

  public Map<String, Object> detail(UUID id) {
    var r = row(id, false);
    readable(r);
    r.put(
        "files",
        db.list(
            "SELECT id,version,filename,mime_type,byte_size,sha256,uploaded_by,created_at FROM"
                + " repository_file WHERE deposit_id=:id ORDER BY version DESC",
            p("id", id)));
    r.put(
        "events",
        db.list(
            "SELECT * FROM repository_event WHERE deposit_id=:id ORDER BY id DESC LIMIT 200",
            p("id", id)));
    r.put(
        "canEdit",
        Actor.role("ADMIN")
            || r.get("owner").equals(Actor.name())
                && permission(Db.uuid(r.get("collectionId")), "DEPOSIT"));
    r.put(
        "canReview",
        permission(Db.uuid(r.get("collectionId")), "REVIEW")
            && (Actor.role("ADMIN") || !r.get("owner").equals(Actor.name())));
    return r;
  }

  @Transactional
  public Map<String, Object> save(UUID id, Deposit b) {
    Actor.allowed(permission(b.collectionId(), "DEPOSIT"));
    boolean create = id == null;
    Problem.require(
        !b.access().equals("EMBARGO") || b.embargoUntil() != null, "Indique el fin del embargo");
    if (b.workId() != null) db.one("SELECT id FROM bf_work WHERE id=:id", p("id", b.workId()));
    if (create) id = UUID.randomUUID();
    else {
      var old = row(id, true);
      editable(old);
      Problem.require(
          Set.of("DRAFT", "REJECTED").contains(old.get("status")),
          "Reabra el depósito antes de editarlo");
      Problem.require(
          Db.uuid(old.get("collectionId")).equals(b.collectionId()),
          "La colección no puede cambiarse");
    }
    var d =
        p(
            "id",
            id,
            "c",
            b.collectionId(),
            "w",
            b.workId(),
            "t",
            b.title(),
            "a",
            b.creator(),
            "d",
            b.description(),
            "l",
            b.language(),
            "k",
            b.keywords() == null ? "" : b.keywords(),
            "license",
            b.license() == null ? "" : b.license(),
            "access",
            b.access(),
            "e",
            b.embargoUntil(),
            "u",
            Actor.name(),
            "v",
            b.version());
    if (create)
      db.update(
          "INSERT INTO"
              + " repository_deposit(id,collection_id,work_id,title,creator,description,language,keywords,license,access,embargo_until,owner)"
              + " VALUES (:id,:c,:w,:t,:a,:d,:l,:k,:license,:access,:e,:u)",
          d);
    else
      Problem.require(
          db.update(
                  "UPDATE repository_deposit SET"
                      + " work_id=:w,title=:t,creator=:a,description=:d,language=:l,keywords=:k,license=:license,access=:access,embargo_until=:e,version=version+1,updated_at=now()"
                      + " WHERE id=:id AND version=:v",
                  d)
              == 1,
          "El depósito cambió. Recargue antes de guardar");
    event(id, create ? "CREATED" : "METADATA_UPDATED", "");
    return detail(id);
  }

  private void event(UUID id, String action, String comment) {
    db.update(
        "INSERT INTO repository_event(deposit_id,actor,action,comment) VALUES (:id,:u,:a,:c)",
        p("id", id, "u", Actor.name(), "a", action, "c", comment));
    db.audit("REPOSITORY_" + action, id);
  }

  @Transactional
  public Map<String, Object> upload(UUID id, MultipartFile file) throws IOException {
    var r = row(id, true);
    editable(r);
    Problem.require(
        Set.of("DRAFT", "REJECTED").contains(r.get("status")),
        "Solo se agregan versiones a borradores");
    if (file.isEmpty() || file.getSize() > 50L * 1024 * 1024)
      throw new Problem(400, "El archivo debe tener entre 1 byte y 50 MiB");
    String name =
        Optional.ofNullable(file.getOriginalFilename()).orElse("documento").replace('\\', '/');
    name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "");
    if (name.isBlank() || name.length() > 250) throw new Problem(400, "Nombre de archivo inválido");
    String ext =
        name.contains(".")
            ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)
            : "";
    String mime =
        switch (ext) {
          case "pdf" -> "application/pdf";
          case "txt" -> "text/plain";
          case "png" -> "image/png";
          case "jpg", "jpeg" -> "image/jpeg";
          case "mp3" -> "audio/mpeg";
          case "mp4" -> "video/mp4";
          case "epub" -> "application/epub+zip";
          default ->
              throw new Problem(400, "Tipos admitidos: PDF, TXT, PNG, JPEG, MP3, MP4 y EPUB");
        };
    byte[] first;
    try (var in = file.getInputStream()) {
      first = in.readNBytes(12);
    }
    if (ext.equals("pdf") && !new String(first, StandardCharsets.ISO_8859_1).startsWith("%PDF-"))
      throw new Problem(400, "El contenido no corresponde a un PDF");
    if (ext.equals("png")
        && (first.length < 8
            || first[0] != (byte) 137
            || first[1] != 80
            || first[2] != 78
            || first[3] != 71)) throw new Problem(400, "PNG inválido");
    if ((ext.equals("jpg") || ext.equals("jpeg"))
        && (first.length < 3
            || first[0] != (byte) 255
            || first[1] != (byte) 216
            || first[2] != (byte) 255)) throw new Problem(400, "JPEG inválido");
    UUID fid = UUID.randomUUID();
    String key = fid + ".blob";
    Path dest = root.resolve(key);
    String sha;
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      try (var in = new DigestInputStream(file.getInputStream(), digest);
          var out = Files.newOutputStream(dest, StandardOpenOption.CREATE_NEW)) {
        in.transferTo(out);
      }
      sha = HexFormat.of().formatHex(digest.digest());
    } catch (Exception e) {
      Files.deleteIfExists(dest);
      throw new IOException("No se pudo guardar el archivo", e);
    }
    // Objetos inmutables. Un rollback puede dejar un huérfano, nunca una referencia a contenido
    // incompleto.
    org.springframework.transaction.support.TransactionSynchronizationManager
        .registerSynchronization(
            new org.springframework.transaction.support.TransactionSynchronization() {
              public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED)
                  try {
                    Files.deleteIfExists(dest);
                  } catch (IOException ignored) {
                  }
              }
            });
    long version =
        db.count(
            "SELECT coalesce(max(version),0)+1 FROM repository_file WHERE deposit_id=:id",
            p("id", id));
    db.update(
        "INSERT INTO"
            + " repository_file(id,deposit_id,version,filename,mime_type,byte_size,sha256,storage_key,uploaded_by)"
            + " VALUES (:f,:d,:v,:n,:m,:b,:s,:k,:u)",
        p(
            "f",
            fid,
            "d",
            id,
            "v",
            version,
            "n",
            name,
            "m",
            mime,
            "b",
            file.getSize(),
            "s",
            sha,
            "k",
            key,
            "u",
            Actor.name()));
    db.update(
        "UPDATE repository_deposit SET version=version+1,updated_at=now() WHERE id=:id",
        p("id", id));
    event(id, "FILE_UPLOADED", "Versión " + version);
    return p("id", fid, "sha256", sha, "version", version);
  }

  @Transactional
  public Map<String, Object> transition(UUID id, String action, String comment) {
    var r = row(id, true);
    String status = r.get("status").toString(), next;
    Object published = r.get("publishedFileId");
    switch (action) {
      case "SUBMIT" -> {
        editable(r);
        Problem.require(
            Set.of("DRAFT", "REJECTED").contains(status), "Estado no válido para enviar");
        Problem.require(
            db.count("SELECT count(*) FROM repository_file WHERE deposit_id=:id", p("id", id)) > 0,
            "Agregue un archivo");
        Problem.require(!r.get("license").toString().isBlank(), "Indique los derechos o licencia");
        next = "SUBMITTED";
      }
      case "PUBLISH", "REJECT" -> {
        Actor.allowed(permission(Db.uuid(r.get("collectionId")), "REVIEW"));
        Actor.allowed(Actor.role("ADMIN") || !r.get("owner").equals(Actor.name()));
        Problem.require(status.equals("SUBMITTED"), "El depósito debe estar en revisión");
        if (action.equals("PUBLISH")) {
          published =
              db.one(
                      "SELECT id FROM repository_file WHERE deposit_id=:id ORDER BY version DESC"
                          + " LIMIT 1",
                      p("id", id))
                  .get("id");
          next = "PUBLISHED";
        } else {
          Problem.require(!comment.isBlank(), "Explique el motivo del rechazo");
          next = "REJECTED";
        }
      }
      case "WITHDRAW" -> {
        Actor.allowed(permission(Db.uuid(r.get("collectionId")), "REVIEW"));
        Problem.require(status.equals("PUBLISHED"), "Solo se retiran publicaciones");
        Problem.require(!comment.isBlank(), "Indique el motivo del retiro");
        next = "WITHDRAWN";
      }
      case "REOPEN" -> {
        editable(r);
        Problem.require(
            Set.of("PUBLISHED", "REJECTED", "WITHDRAWN").contains(status),
            "No se puede reabrir este estado");
        next = "DRAFT";
      }
      default -> throw new Problem(400, "Transición desconocida");
    }
    db.update(
        "UPDATE repository_deposit SET"
            + " status=:s,published_file_id=:f,version=version+1,updated_at=now() WHERE id=:id",
        p("id", id, "s", next, "f", published));
    event(id, action, comment);
    if (r.get("workId") != null) db.dirty(Db.uuid(r.get("workId")));
    return detail(id);
  }

  private boolean publicFile(Map<String, Object> d) {
    return d.get("status").equals("PUBLISHED")
        && (d.get("access").equals("PUBLIC")
            || d.get("access").equals("EMBARGO")
                && !LocalDate.parse(d.get("embargoUntil").toString().substring(0, 10))
                    .isAfter(LocalDate.now()));
  }

  public Map<String, Object> publicList(String q, int page) {
    String from =
        " FROM repository_deposit d JOIN repository_collection c ON c.id=d.collection_id WHERE"
            + " d.status='PUBLISHED' AND (d.title ILIKE :q OR d.creator ILIKE :q OR d.keywords"
            + " ILIKE :q)";
    return db.page(
        "SELECT"
            + " d.id,d.title,d.creator,d.description,d.language,d.keywords,d.license,d.access,d.embargo_until,d.work_id,d.published_file_id,c.name"
            + " AS collection"
            + from
            + " ORDER BY d.updated_at DESC",
        "SELECT count(*)" + from,
        p("q", "%" + q + "%"),
        page,
        20);
  }

  public ResponseEntity<Resource> download(UUID fileId, boolean publicOnly) {
    var f = db.one("SELECT * FROM repository_file WHERE id=:id", p("id", fileId));
    var d = row(Db.uuid(f.get("depositId")), false);
    if (publicOnly) {
      if (!d.get("status").equals("PUBLISHED") || !fileId.equals(d.get("publishedFileId")))
        throw new Problem(404, "Archivo no publicado");
      Actor.allowed(publicFile(d) || permission(Db.uuid(d.get("collectionId")), "READ"));
    } else readable(d);
    Path path = root.resolve(f.get("storageKey").toString()).normalize();
    if (!path.startsWith(root) || !Files.isRegularFile(path))
      throw new Problem(404, "Archivo no disponible");
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(f.get("mimeType").toString()))
        .contentLength(((Number) f.get("byteSize")).longValue())
        .header("X-Content-Type-Options", "nosniff")
        .header("Cache-Control", "private, no-store")
        .header("Content-Security-Policy", "sandbox")
        .header(
            "Content-Disposition",
            ContentDisposition.attachment()
                .filename(f.get("filename").toString(), StandardCharsets.UTF_8)
                .build()
                .toString())
        .body(new FileSystemResource(path));
  }
}
