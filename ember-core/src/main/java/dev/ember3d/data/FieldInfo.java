package dev.ember3d.data;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A component field that data can set (F3-003), with its value on a new instance.
 *
 * @param help what tools show beside it (F3-107), or null
 */
@PublicApi
public record FieldInfo(String name, Class<?> type, Object defaultValue, FieldHelp help) {

    public FieldInfo(String name, Class<?> type, Object defaultValue) {
        this(name, type, defaultValue, null);
    }
}
