package dev.ember3d.data;

import dev.ember3d.core.PublicApi;

/** A component field that data can set (F3-003), with its value on a new instance. */
@PublicApi
public record FieldInfo(String name, Class<?> type, Object defaultValue) {
}
