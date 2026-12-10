package org.biblioframe.core;

import java.util.UUID;

/** Puertos de colaboración: los módulos de negocio sólo dependen de core. */
public final class Contracts {
  private Contracts() {}

  public record Copy(
      UUID id, UUID instanceId, UUID workId, UUID libraryId, String barcode, String status) {}

  public interface Catalog {
    UUID workOf(UUID instanceId);

    void lockWork(UUID workId);
  }

  public interface Inventory {
    Copy lock(String barcode);

    void loan(Copy copy);

    void giveBack(Copy copy);

    UUID add(UUID instanceId, UUID libraryId, String barcode, String shelfmark);
  }
}
