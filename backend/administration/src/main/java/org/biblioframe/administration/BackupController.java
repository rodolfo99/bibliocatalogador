package org.biblioframe.administration;

import static org.biblioframe.core.Db.p;

import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.biblioframe.core.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.*;
import org.springframework.http.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/backups")
public class BackupController {
  private final Db db;
  private final Path root, repository;
  private final String url, user, password;
  private final TransactionTemplate tx;

  public BackupController(
      Db db,
      PlatformTransactionManager manager,
      @Value("${app.backup-directory:./data/backups}") String root,
      @Value("${app.repository-directory}") String repository,
      @Value("${spring.datasource.url}") String url,
      @Value("${spring.datasource.username}") String user,
      @Value("${spring.datasource.password}") String password)
      throws IOException {
    this.db = db;
    this.tx = new TransactionTemplate(manager);
    this.root = Path.of(root).toAbsolutePath().normalize();
    this.repository = Path.of(repository).toAbsolutePath().normalize();
    this.url = url;
    this.user = user;
    this.password = password;
    Files.createDirectories(this.root);
  }

  @GetMapping
  @PreAuthorize("hasRole('ADMIN')")
  public Object list() {
    return db.list("SELECT * FROM backup_job ORDER BY created_at DESC LIMIT 100", p());
  }

  @PostMapping
  @PreAuthorize("hasRole('ADMIN')")
  public Object queue() {
    Problem.require(
        db.count("SELECT count(*) FROM backup_job WHERE status IN ('QUEUED','RUNNING')", p()) == 0,
        "Ya hay un respaldo pendiente");
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO backup_job(id,status,actor) VALUES (:id,'QUEUED',:u)",
        p("id", id, "u", Actor.name()));
    db.audit("BACKUP_REQUESTED", id);
    return p("id", id);
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<Resource> download(@PathVariable UUID id) {
    var r = db.one("SELECT * FROM backup_job WHERE id=:id AND status='DONE'", p("id", id));
    Path path = root.resolve(id + ".zip");
    if (!Files.isRegularFile(path)) throw new Problem(404, "Respaldo no disponible");
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType("application/zip"))
        .header("Content-Disposition", "attachment; filename=\"biblioframe-" + id + ".zip\"")
        .header("Cache-Control", "no-store")
        .body(new FileSystemResource(path));
  }

  // Los métodos del planificador no se exponen por HTTP; el worker no hereda la sesión web.
  @Scheduled(cron = "${app.backup-cron:-}")
  public void scheduledBackup() {
    if (db.count("SELECT count(*) FROM backup_job WHERE status IN ('QUEUED','RUNNING')", p()) == 0)
      db.update(
          "INSERT INTO backup_job(id,status,actor) VALUES (:id,'QUEUED','scheduler')",
          p("id", UUID.randomUUID()));
  }

  @Scheduled(fixedDelay = 5000)
  public synchronized void run() {
    var job =
        tx.execute(
            status -> {
              var rows =
                  db.list(
                      "SELECT id FROM backup_job WHERE status='QUEUED' ORDER BY created_at LIMIT 1"
                          + " FOR UPDATE SKIP LOCKED",
                      p());
              if (rows.isEmpty()) return null;
              var id = rows.getFirst().get("id");
              db.update("UPDATE backup_job SET status='RUNNING' WHERE id=:id", p("id", id));
              return id;
            });
    if (job == null) return;
    Path dump = root.resolve(job + ".dump.tmp"),
        zip = root.resolve(job + ".zip.tmp"),
        log = root.resolve(job + ".log.tmp");
    Process process = null;
    try {
      URI uri = URI.create(url.substring(5));
      String database = uri.getPath().substring(1);
      var builder =
          new ProcessBuilder(
              "pg_dump",
              "--host",
              uri.getHost(),
              "--port",
              String.valueOf(uri.getPort() < 0 ? 5432 : uri.getPort()),
              "--username",
              user,
              "--dbname",
              database,
              "--format=custom",
              "--no-owner",
              "--no-privileges",
              "--file",
              dump.toString());
      builder.environment().put("PGPASSWORD", password);
      builder.environment().put("PGCONNECT_TIMEOUT", "15");
      builder.redirectErrorStream(true).redirectOutput(log.toFile());
      process = builder.start();
      if (!process.waitFor(30, java.util.concurrent.TimeUnit.MINUTES)) {
        process.destroyForcibly();
        throw new IOException("Tiempo de respaldo excedido");
      }
      if (process.exitValue() != 0) throw new IOException("pg_dump no pudo completar el respaldo");
      try (var out =
          new ZipOutputStream(Files.newOutputStream(zip, StandardOpenOption.CREATE_NEW))) {
        out.putNextEntry(new ZipEntry("database.dump"));
        Files.copy(dump, out);
        out.closeEntry();
        try (var files = Files.list(repository)) {
          for (Path file :
              files
                  .filter(x -> x.getFileName().toString().matches("[a-f0-9-]{36}\\.blob"))
                  .sorted()
                  .toList()) {
            try (var in = Files.newInputStream(file)) {
              out.putNextEntry(new ZipEntry("repository/" + file.getFileName()));
              in.transferTo(out);
              out.closeEntry();
            } catch (NoSuchFileException ignored) {
            }
          }
        }
        out.putNextEntry(new ZipEntry("README.txt"));
        out.write(
            "BiblioFrame 2.0. Restaurar database.dump en una base vacía y repository/ en REPOSITORY_DIRECTORY. Revocar sesiones y reconstruir RDF. Ver docs/OPERACION-V2.md.\n"
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        out.closeEntry();
      }
      Files.move(zip, root.resolve(job + ".zip"), StandardCopyOption.ATOMIC_MOVE);
      db.update(
          "UPDATE backup_job SET status='DONE',completed_at=now(),byte_size=:s WHERE id=:id",
          p("id", job, "s", Files.size(root.resolve(job + ".zip"))));
    } catch (Exception e) {
      if (process != null && process.isAlive()) process.destroyForcibly();
      db.update(
          "UPDATE backup_job SET status='FAILED',completed_at=now(),message='No se pudo completar"
              + " el respaldo. Verifique pg_dump, conectividad y almacenamiento del servidor.'"
              + " WHERE id=:id",
          p("id", job));
    } finally {
      for (Path f : List.of(dump, zip, log))
        try {
          Files.deleteIfExists(f);
        } catch (IOException ignored) {
        }
    }
  }
}
