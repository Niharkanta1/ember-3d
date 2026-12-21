package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;

/** Bytes that are not a saved navmesh, or one built with other settings ({@link NavMeshBytes#read}). */
@PublicApi
public final class NavMeshFormatException extends RuntimeException {

    public NavMeshFormatException(String message) {
        super(message);
    }

    public NavMeshFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
