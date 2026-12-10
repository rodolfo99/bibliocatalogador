package org.biblioframe.repository;

import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/public/repository")
public class RepositoryPublicController {
  private final RepositoryService s;

  public RepositoryPublicController(RepositoryService s) {
    this.s = s;
  }

  @GetMapping
  public Object list(
      @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page) {
    return s.publicList(q, page);
  }

  @GetMapping("/files/{id}")
  public ResponseEntity<Resource> download(@PathVariable UUID id) {
    return s.download(id, true);
  }
}
