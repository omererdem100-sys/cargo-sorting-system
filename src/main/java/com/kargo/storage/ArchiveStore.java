package com.kargo.storage;

import java.time.Instant;
import java.util.List;

/** Cargo archive, operation history and the administrator account. */
public interface ArchiveStore extends OperationStore, AutoCloseable {
    record Event(Instant time, String type, String barcode, String description) {}

    List<Event> events();
    boolean hasAdministrator();
    void createAdministrator(String username, char[] password);
    boolean authenticate(String username, char[] password);
    boolean changePassword(String username, char[] oldPassword, char[] newPassword);
    void audit(String kind, String username);

    @Override void close();
}
